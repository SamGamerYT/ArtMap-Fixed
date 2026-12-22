package me.Fupery.ArtMap.Preview;

import me.Fupery.ArtMap.ArtMap;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.UUID;

abstract class TimedPreview implements Preview {
    private Timeout timeout;

    @Override
    public boolean start(Player player) {
        ArtMap plugin = ArtMap.instance();
        plugin.getScheduler().getTaskHandler(timeout = new Timeout(plugin, player.getUniqueId())).runLater(false, 300);
        return true;
    }

    @Override
    public boolean end(Player player) {
        timeout.cancel();
        return true;
    }

    private static class Timeout extends BukkitRunnable {

        private final ArtMap plugin;
        private final UUID player;

        public Timeout(ArtMap plugin, UUID player) {
            this.plugin = plugin;
            this.player = player;
        }

        @Override
        public void run() {
            plugin.getPreviewManager().endPreview(player);
        }
    }
}
