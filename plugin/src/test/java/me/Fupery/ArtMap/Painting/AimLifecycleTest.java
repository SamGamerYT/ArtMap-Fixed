package me.Fupery.ArtMap.Painting;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import me.Fupery.ArtMap.ArtMap;
import me.Fupery.ArtMap.Easel.Easel;
import me.Fupery.ArtMap.IO.Database.Map;
import me.Fupery.ArtMap.IO.Protocol.In.Packet.ArtistPacket;
import me.Fupery.ArtMap.IO.Protocol.In.Packet.PacketType;
import me.Fupery.ArtMap.mocks.PluginTestSupport;

class AimLifecycleTest extends PluginTestSupport {
    @BeforeAll static void setup() throws Exception { bootstrap(); }
    @Test void initialOrientationRotationThenImmediateStrokeAndTeardown() throws Exception {
        Player player=statefulPlayer("AimTest");
        when(player.getLocation()).thenReturn(new Location(null,0,64,0,20,-10));
        Easel easel=mock(Easel.class); when(easel.seatUser(player)).thenReturn(true);
        Map map=new Map(19001); ArtistHandler handler=new ArtistHandler();
        handler.addPlayer(player,easel,map,0);
        ArtSession session=handler.getCurrentSession(player);
        java.lang.reflect.Field f=ArtSession.class.getDeclaredField("canvas"); f.setAccessible(true);
        CanvasRenderer renderer=(CanvasRenderer)f.get(session);
        Cursor expected=new Cursor(0,ArtMap.instance().getPixelTable()); expected.setRotation(20,-10);
        assertArrayEquals(new byte[]{(byte)expected.getX(),(byte)expected.getY()},renderer.getCurrentPixel());
        player.getInventory().setItemInMainHand(item(Material.RED_DYE));
        Thread.sleep(200); // only the existing brush cooldown; no wait between LOOK and the click
        assertTrue(handler.handlePacket(player,new ArtistPacket.PacketLook(-12,14,"POSITION_LOOK")));
        expected.setRotation(-12,14);
        handler.handlePacket(player,new ArtistPacket.PacketInteract(ArtistPacket.PacketInteract.InteractType.ATTACK));
        assertEquals(ArtMap.instance().getDyePalette().getDye(item(Material.RED_DYE)).getColour(),renderer.getPixel(expected.getX(),expected.getY()));
        handler.removePlayer(player);
        assertFalse(session.isActive());
        assertTrue(handler.handlePacket(player,new ArtistPacket.PacketLook(30,20)));
        session.updatePosition(30,20); // an already-dispatched late callback also cannot touch a stopped renderer
        handler.stop();
        assertTrue(handler.handlePacket(player,new ArtistPacket.PacketArmSwing()));
        assertFalse(handler.containsPlayer(player));
    }

    @Test void translatedAttackSwingIsOneGestureInEitherOrder() {
        Player player=statefulPlayer("DuplicateTest");
        ArtSession session=new ArtSession(player,mock(Easel.class),new Map(19002),0);
        assertTrue(session.acceptLeftClick(PacketType.INTERACT));
        assertFalse(session.acceptLeftClick(PacketType.ARM_ANIMATION));
        assertTrue(session.acceptLeftClick(PacketType.ARM_ANIMATION));
        assertFalse(session.acceptLeftClick(PacketType.INTERACT));
        assertTrue(session.acceptLeftClick(PacketType.ARM_ANIMATION));
        assertTrue(session.acceptLeftClick(PacketType.ARM_ANIMATION),"successive ordinary swings still use brush cooldowns");
        assertTrue(session.beginSaveDialog()); assertFalse(session.beginSaveDialog());
        session.closeSaveDialog(); assertTrue(session.beginSaveDialog());
    }

    @Test void experimentalProjectionAppliesOnlyToDetectedBedrockPlayers() throws Exception {
        Player player=statefulPlayer("PlatformAim");
        when(player.getEyeLocation()).thenReturn(new Location(null,10,64,18));
        when(player.getLocation()).thenReturn(new Location(null,10,62.38,18,0,0));
        Easel easel=mock(Easel.class);
        when(easel.seatUser(player)).thenReturn(true);
        when(easel.isSeated(player)).thenReturn(true);
        when(easel.getCanvasLocation()).thenReturn(new Location(null,10,64,20));
        when(easel.getFacing()).thenReturn(org.bukkit.block.BlockFace.NORTH);
        var detector=mock(me.Fupery.ArtMap.Compatibility.BedrockPlayers.class);
        when(ArtMap.instance().getBedrockPlayers()).thenReturn(detector);
        var config=ArtMap.instance().getConfig();
        Object originalMode = config.get("bedrockCursor.mode");
        config.set("bedrockCursor.mode", null);
        config.set("bedrockCursor.ray-projection",true);
        config.set("bedrockCursor.eye-up",.25);
        var handler = new ArtistHandler();
        try {
            when(detector.detect(player.getUniqueId())).thenReturn(
                    new me.Fupery.ArtMap.Compatibility.BedrockPlayers.Detection("Bedrock", "Geyser", "matched"));
            handler.addPlayer(player,easel,new Map(19003),0);
            ArtSession bedrock=handler.getCurrentSession(player);
            java.lang.reflect.Field field=ArtSession.class.getDeclaredField("canvas"); field.setAccessible(true);
            var renderer = (CanvasRenderer)field.get(bedrock);
            bedrock.cursor().prepareStroke(player);
            assertNull(renderer.getCurrentPixel(), "Bukkit orientation does not initialize Bedrock packet aim");
            handler.handlePacket(player, new ArtistPacket.PacketLook(0, 0, "POSITION_LOOK"));
            bedrock.cursor().prepareStroke(player);
            assertArrayEquals(new byte[]{16,8},renderer.getCurrentPixel());

            when(player.getEyeLocation()).thenReturn(new Location(null,9.75,64.125,18));
            when(player.getLocation()).thenReturn(new Location(null,9.75,62.5,18,160,75));
            player.getInventory().setItemInMainHand(item(Material.RED_DYE));
            java.lang.reflect.Field stroke=ArtSession.class.getDeclaredField("lastStroke"); stroke.setAccessible(true);
            stroke.setLong(bedrock, 0);
            bedrock.cursor().startTrace();
            handler.handlePacket(player, new ArtistPacket.PacketArmSwing());
            assertArrayEquals(new byte[]{24,4},renderer.getCurrentPixel(),
                    "The stroke uses the new eye position and still uses the previous valid packet yaw/pitch");
            assertEquals(ArtMap.instance().getDyePalette().getDye(item(Material.RED_DYE)).getColour(), renderer.getPixel(24,4));
            bedrock.cursor().stopTrace();
            var csv = java.nio.file.Files.readAllLines(ArtMap.instance().getDataFolder().toPath()
                    .resolve("bedrock-cursor-trace.csv"));
            assertEquals(2, csv.size());
            assertEquals(csv.get(0).split(",", -1).length, csv.get(1).split(",", -1).length);
            assertTrue(csv.get(1).contains(",Bedrock,Geyser,PROJECTION,ARM_ANIMATION,accepted,POSITION_LOOK,"));
            assertTrue(csv.get(1).endsWith(",24,4,,1,24,4,true"));
            assertFalse(csv.get(1).contains(player.getName()));

            handler.handlePacket(player, new ArtistPacket.PacketLook(90, 0, "LOOK"));
            bedrock.cursor().prepareStroke(player);
            assertNull(renderer.getCurrentPixel());
            handler.removePlayer(player);
            ArtSession java=new ArtSession(player,easel,new Map(19004),0);
            java.updatePosition(0, 0);
            Cursor expected=new Cursor(0,ArtMap.instance().getPixelTable()); expected.setRotation(0,0);
            assertArrayEquals(new byte[]{(byte)expected.getX(),(byte)expected.getY()},((CanvasRenderer)field.get(java)).getCurrentPixel());
        } finally {
            handler.removePlayer(player);
            config.set("bedrockCursor.mode", originalMode);
            config.set("bedrockCursor.ray-projection",false); config.set("bedrockCursor.eye-up",0);
            when(ArtMap.instance().getBedrockPlayers()).thenReturn(null);
        }
    }

    @Test void calibrationCanCancelRepeatAndCloseWithoutWritingArtwork() throws Exception {
        Player player = statefulPlayer("Calibration");
        Easel easel = mock(Easel.class);
        when(easel.isSeated(player)).thenReturn(true);
        var provider = mock(me.Fupery.ArtMap.Compatibility.BedrockPlayers.class);
        when(provider.detect(player.getUniqueId())).thenReturn(
                new me.Fupery.ArtMap.Compatibility.BedrockPlayers.Detection("Bedrock", "Floodgate", "matched"));
        var plugin = ArtMap.instance();
        when(plugin.getBedrockPlayers()).thenReturn(provider);
        var config = plugin.getConfig();
        Object previous = config.get("bedrockCursor.mode");
        config.set("bedrockCursor.mode", "auto");
        try {
            Map map = mock(Map.class);
            when(map.readData()).thenReturn(new byte[128 * 128]);
            var view = mock(org.bukkit.map.MapView.class);
            when(map.getMap()).thenReturn(view);
            CanvasRenderer canvas = new CanvasRenderer(map, 0);
            var cursor = new SessionCursor(plugin, easel, canvas, map);
            cursor.detect(player);
            assertTrue(cursor.status().contains("mode=LEGACY"));
            cursor.calibrationCommand(player, "start");
            assertTrue(cursor.calibrating());
            var overlay = org.mockito.ArgumentCaptor.forClass(org.bukkit.map.MapRenderer.class);
            verify(view).addRenderer(overlay.capture());
            cursor.confirm(player, "ARM_ANIMATION");
            assertEquals(0, ((CalibrationOverlay) overlay.getValue()).count(), "uninitialized aim did not capture");
            cursor.calibrationCommand(player, "cancel");
            assertFalse(cursor.calibrating());
            verify(view).removeRenderer(overlay.getValue());
            cursor.calibrationCommand(player, "start");
            cursor.close(player);
            assertFalse(cursor.calibrating());
            verify(view, times(2)).removeRenderer(any(CalibrationOverlay.class));
            verify(map, never()).setMap(any(), anyBoolean());
            assertArrayEquals(new byte[128 * 128], canvas.getMap());
        } finally {
            when(plugin.getBedrockPlayers()).thenReturn(null);
            config.set("bedrockCursor.mode", previous);
        }
    }
}
