package artmap.integration;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

import com.comphenix.protocol.ProtocolLibrary;

import org.bukkit.Bukkit;
import org.bukkit.Keyed;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

/** Read-only observer used by the isolated server tests. */
public final class LifecycleProbe extends JavaPlugin implements Listener {
    private final List<WeakReference<ClassLoader>> loaders = new ArrayList<>();

    @Override
    public void onEnable() {
        Bukkit.getPluginManager().registerEvents(this, this);
        remember(Bukkit.getPluginManager().getPlugin("ArtMap"));
    }

    @EventHandler
    public void onPluginEnable(PluginEnableEvent event) {
        remember(event.getPlugin());
    }

    private void remember(Plugin plugin) {
        if (!isArtMap(plugin)) return;
        ClassLoader loader = plugin.getClass().getClassLoader();
        if (loaders.stream().noneMatch(reference -> reference.get() == loader)) {
            loaders.add(new WeakReference<>(loader));
        }
    }

    private static boolean isArtMap(Plugin plugin) {
        return plugin != null && plugin.getName().equals("ArtMap");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (sender != Bukkit.getConsoleSender()) return false;
        if (args.length > 0 && args[0].equals("gc")) System.gc();
        Plugin plugin = Bukkit.getPluginManager().getPlugin("ArtMap");
        ClassLoader active = plugin == null ? null : plugin.getClass().getClassLoader();
        int events = 0;
        for (HandlerList handlers : HandlerList.getHandlerLists()) {
            for (var listener : handlers.getRegisteredListeners()) {
                if (isArtMap(listener.getPlugin())) events++;
            }
        }
        long packets = ProtocolLibrary.getProtocolManager().getPacketListeners().stream()
                .filter(listener -> isArtMap(listener.getPlugin())).count();
        long pending = Bukkit.getScheduler().getPendingTasks().stream()
                .filter(task -> isArtMap(task.getOwner())).count();
        long running = Bukkit.getScheduler().getActiveWorkers().stream()
                .filter(worker -> isArtMap(worker.getOwner())).count();
        int recipes = 0;
        var iterator = Bukkit.recipeIterator();
        while (iterator.hasNext()) {
            if (iterator.next() instanceof Keyed recipe && recipe.getKey().getNamespace().equals("artmap")) recipes++;
        }
        int old = 0;
        for (var reference : loaders) {
            ClassLoader loader = reference.get();
            if (loader != null && loader != active) old++;
        }
        sender.sendMessage("ARTMAP_SAMPLE events=" + events + " packets=" + packets + " pending=" + pending
                + " running=" + running + " recipes=" + recipes + " old=" + old + " seen=" + loaders.size());
        return true;
    }
}
