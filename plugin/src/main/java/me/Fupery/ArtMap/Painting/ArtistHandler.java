package me.Fupery.ArtMap.Painting;

import java.io.IOException;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import me.Fupery.ArtMap.ArtMap;
import me.Fupery.ArtMap.api.Config.Lang;
import me.Fupery.ArtMap.api.Exception.ArtMapException;
import me.Fupery.ArtMap.api.Exception.DuplicateArtworkException;
import me.Fupery.ArtMap.api.Exception.PermissionException;
import me.Fupery.ArtMap.Easel.Canvas;
import me.Fupery.ArtMap.Easel.Easel;
import me.Fupery.ArtMap.Easel.EaselEffect;
import me.Fupery.ArtMap.IO.MapArt;
import me.Fupery.ArtMap.IO.TitleFilter;
import me.Fupery.ArtMap.IO.Database.Map;
import me.Fupery.ArtMap.IO.Protocol.In.Packet.ArtistPacket;
import me.Fupery.ArtMap.IO.Protocol.In.PacketReceiver;
import me.Fupery.ArtMap.IO.Protocol.In.Packet.ArtistPacket.PacketInteract.InteractType;
import me.Fupery.ArtMap.IO.Protocol.In.Packet.PacketType;
import me.Fupery.ArtMap.IO.Protocol.ProtocolHandler;
import me.Fupery.ArtMap.Painting.Brush.BrushAction;
import me.Fupery.ArtMap.Recipe.ArtMaterial;
import me.Fupery.ArtMap.Utils.ItemUtils;
import me.Fupery.ArtMap.api.Painting.IArtistHandler;
import net.wesjd.anvilgui.AnvilGUI;

public class ArtistHandler implements IArtistHandler {

	private final ConcurrentHashMap<UUID, ArtSession> artists;
	private boolean stopped;
	private final Set<String> reportedCursorStatuses = new HashSet<>();
	private ArtSession tracedSession;

	public ArtistHandler() {
		artists = new ConcurrentHashMap<>();
	}

	public boolean handlePacket(Player sender, ArtistPacket packet) {
		if (stopped || packet == null || sender == null) {
			return true;
		}
		ArtSession session = artists.get(sender.getUniqueId());
		if (session != null && session.isActive()) {
			PacketType type = packet.getType();
			SessionCursor cursor = session.cursor();
			String source = type == PacketType.INTERACT
					? "USE_ENTITY_" + ((ArtistPacket.PacketInteract) packet).getInteraction() : type.name();

			if (type == PacketType.LOOK) {
				ArtistPacket.PacketLook packetLook = (ArtistPacket.PacketLook) packet;
				session.updatePosition(packetLook.getYaw(), packetLook.getPitch(), packetLook.getSource());
				return true;
			} else if ((type == PacketType.ARM_ANIMATION || type == PacketType.INTERACT
					&& ((ArtistPacket.PacketInteract) packet).getInteraction() == InteractType.ATTACK)
					&& !session.acceptLeftClick(type)) {
				cursor.record(sender, source, "deduplicated", null);
				return type != PacketType.INTERACT;
			} else if (cursor.calibrating() && (type == PacketType.INTERACT || type == PacketType.ARM_ANIMATION)) {
				if (type == PacketType.ARM_ANIMATION || ((ArtistPacket.PacketInteract) packet).getInteraction() == InteractType.ATTACK)
					cursor.confirm(sender, source);
				else cursor.record(sender, source, "calibration_interaction_ignored", null);
				return false;
				// Handle Save brush
			} else if ((type == PacketType.INTERACT || type == PacketType.ARM_ANIMATION) && ArtMaterial
					.getCraftItemType(sender.getInventory().getItemInMainHand()) == ArtMaterial.PAINT_BRUSH) {
				cursor.record(sender, source, "save_tool", null);
				return this.handlePaintBrush(sender, session);
			} else if (type == PacketType.ARM_ANIMATION) {
				// Through MC 1.21.11 the client sent USE_ENTITY ATTACK for a canvas left-click; from 26.1 it only
				// swings (26.3: punches, which arrives here as the same packet), so treat the swing as a click (#373).
				// Trailing swings are absorbed by the brush cooldown.
				session.paint(sender.getInventory().getItemInMainHand(), BrushAction.LEFT_CLICK, source);
				session.sendMap(sender);
				return true;
			} else if (type == PacketType.INTERACT) {
				InteractType click = ((ArtistPacket.PacketInteract) packet).getInteraction();
				session.paint(sender.getInventory().getItemInMainHand(),
						(click == InteractType.ATTACK) ? BrushAction.LEFT_CLICK : BrushAction.RIGHT_CLICK, source);
				session.sendMap(sender);
				return false;
			}
		} else {
			try {
				removePlayer(sender);
			} catch (SQLException | IOException e) {
				ArtMap.instance().getLogger().log(Level.SEVERE, "Error exiting art session!", e);
			}
		}
		return true;
	}

	private boolean handlePaintBrush(Player sender, ArtSession session) {
		// check if the paintbrush has been disabled
		if (ArtMap.instance().getConfiguration().DISABLE_PAINTBRUSH) {
			Lang.PAINTBRUSH_DISABLED.send(sender);
			return false;
		}

		// handle click with paint brush in main hand causes save
		if (sender.isInsideVehicle() && ArtMap.instance().getArtistHandler().containsPlayer(sender)) {
			if (!session.beginSaveDialog()) return true;
			ArtMap.instance().getScheduler().SYNC.run(() -> {
				if (stopped || artists.get(sender.getUniqueId()) != session || !session.isActive()) {
					session.closeSaveDialog();
					return;
				}
				AnvilGUI.Builder builder = new AnvilGUI.Builder();
				builder.plugin(ArtMap.instance()).text("Title?").onClose(snapshot -> session.closeSaveDialog()).onClick((slot, snapshot) -> {
					//ignore anything that isnt the output slot
					if(slot != AnvilGUI.Slot.OUTPUT) {
						return Collections.emptyList();
					}
					String title = snapshot.getText();
					TitleFilter filter = new TitleFilter(Lang.Filter.ILLEGAL_EXPRESSIONS.get());
					if (title == null || !filter.check(title)) {
						sender.sendMessage(Lang.BAD_TITLE.get());
						return Arrays.asList(AnvilGUI.ResponseAction.close());
					}
					Easel easel = session.getEasel();
					ArtMap.instance().getScheduler().SYNC.run(() -> {
						if (stopped || artists.get(sender.getUniqueId()) != session || !session.isActive()) return;
						try {
							Canvas canvas = Canvas.getCanvas(easel.getItem()).orElseThrow(()-> new ArtMapException("Failed to retrieve canvas!"));
							MapArt art1 = ArtMap.instance().getArtDatabase().saveArtwork(canvas, title, sender);
							ArtMap.instance().getArtistHandler().removePlayer(sender);
							easel.setItem(new ItemStack(Material.AIR));
							ItemUtils.giveItem(sender, art1.getMapItem());
							sender.sendMessage(String.format(Lang.PREFIX + Lang.SAVE_SUCCESS.get(), title));
							easel.playEffect(EaselEffect.SAVE_ARTWORK);
						} catch (DuplicateArtworkException | PermissionException e) {
							sender.sendMessage(e.getMessage());
						} catch (SQLException | IOException | NoSuchFieldException | IllegalAccessException | ArtMapException sqe) {
							sender.sendMessage(String.format(Lang.PREFIX + Lang.SAVE_FAILURE.get(), title));
							ArtMap.instance().getLogger().log(Level.SEVERE, "Error saving artwork!", sqe);
						} 
					});
					return Arrays.asList(AnvilGUI.ResponseAction.close());
				});
				session.setSaveDialog(builder.open(sender));
			});
			return true;
		}
		return false;
	}

	public void addPlayer(final Player player, Easel easel, Map map, int yawOffset)
			throws ReflectiveOperationException, SQLException, IOException {
		if (stopped || containsPlayer(player)) return;
		ArtSession session = new ArtSession(player, easel, map, yawOffset);
		if (session.start(player)) {
			ArtMap.instance().getProtocolManager().getPacketReceiver().injectPlayer(player);
			artists.put(player.getUniqueId(), session);
			session.setActive(true);
			var cursor = session.cursor();
			String status = cursor.status();
			ArtMap plugin = ArtMap.instance();
			if (plugin.getConfig().getBoolean("bedrockCursor.diagnostics", false)
					|| cursor.hasFallback() && reportedCursorStatuses.add(status))
				plugin.getLogger().info("ArtMap cursor " + status);
		}
	}

	public void cursorCommand(Player player, String command, String action) {
		if (stopped) return;
		var session = getCurrentSession(player);
		try {
			if (command.equals("calibrate")) {
				if (session == null || !session.isActive()) {
					if (action.equals("reset")) {
						new CalibrationStore(ArtMap.instance().getDataFolder().toPath().resolve("bedrock-calibration"))
								.reset(player.getUniqueId());
						player.sendMessage("Saved Bedrock calibration cleared.");
					} else player.sendMessage("Mount an easel to inspect or calibrate your cursor.");
					return;
				}
				session.cursor().detect(player);
				session.cursor().calibrationCommand(player, action);
			} else if (action.equals("stop") && tracedSession != null) {
				tracedSession.cursor().stopTrace();
				tracedSession = null;
				player.sendMessage("Cursor trace saved to bedrock-cursor-trace.csv.");
			} else if (action.equals("start") && session != null && session.isActive()) {
				if (tracedSession != null && tracedSession.cursor().tracing()) {
					player.sendMessage("A cursor trace is already active. Stop it before starting another.");
					return;
				}
				tracedSession = session;
				session.cursor().startTrace();
				player.sendMessage("Recording up to " + CursorTrace.MAX_ROWS + " events. Stop or dismount to export.");
			} else {
				player.sendMessage("While mounted, use /art cursortrace start. Use /art cursortrace stop to export.");
			}
		} catch (IOException error) {
			ArtMap.instance().getLogger().log(Level.WARNING, "ArtMap cursor file operation failed.", error);
			player.sendMessage("Could not read or save cursor data. Check the server log.");
		}
	}

	public Easel getEasel(Player player) {
		if (artists.containsKey(player.getUniqueId())) {
			return artists.get(player.getUniqueId()).getEasel();
		}
		return null;
	}

	public boolean containsPlayer(Player player) {
		if(player==null) {
			return false;
		}
		return (artists.containsKey(player.getUniqueId()));
	}

	public boolean containsPlayer(UUID player) {
		if(player==null) {
			return false;
		}
		return artists.containsKey(player);
	}

	public void removePlayer(final Player player) throws SQLException, IOException {
		if (player == null)
			return;// just for safety :)
		// Remove the map entry first: bailing out on !isActive() stranded players in `artists` and cancelled
		// all their USE_ENTITY packets, so item frames silently stopped working (#376).
		ArtSession session = artists.remove(player.getUniqueId());
		if (session == null)
			return;
		try {
			if (session.isActive())
				session.end(player);
		} finally {
			if (tracedSession == session) tracedSession = null;
			PacketReceiver receiver = getPacketReceiver();
			if (receiver != null) receiver.uninjectPlayer(player);
		}
	}

	public ArtSession getCurrentSession(Player player) {
		return artists.get(player.getUniqueId());
	}

	public ArtSession getCurrentSession(UUID player) {
		return artists.get(player);
	}

	private void clearPlayers() {
		for (UUID uuid : artists.keySet()) {
			try {
				removePlayer(Bukkit.getPlayer(uuid));
			} catch (SQLException | IOException | RuntimeException e) {
				ArtMap.instance().getLogger().log(Level.SEVERE,"Error clearing players art session!",e);
			}
		}
	}

	public Set<UUID> getArtists() {
		return artists.keySet();
	}

	public void stop() {
		if (stopped) return;
		stopped = true;
		try {
			clearPlayers();
		} finally {
			artists.clear();
			tracedSession = null;
			PacketReceiver receiver = getPacketReceiver();
			if (receiver != null) receiver.close();
		}
	}

	private PacketReceiver getPacketReceiver() {
		ProtocolHandler protocolHandler = ArtMap.instance() == null ? null : ArtMap.instance().getProtocolManager();
		return protocolHandler == null ? null : protocolHandler.getPacketReceiver();
	}
}
