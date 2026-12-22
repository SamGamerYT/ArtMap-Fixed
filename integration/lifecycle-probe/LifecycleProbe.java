package artmap.integration;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;
import java.util.concurrent.Callable;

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

/** Lifecycle observer and deterministic fixtures for isolated servers. */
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
        if (args.length > 0 && args[0].equals("handoff")) {
            return handoffFixture(sender, plugin);
        }
        if (args.length > 0 && args[0].equals("database")) {
            return databaseFixture(sender, plugin);
        }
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

    private boolean handoffFixture(CommandSender sender, Plugin owner) {
        try {
            Object scheduler = owner.getClass().getMethod("getScheduler").invoke(owner);
            var callSync = scheduler.getClass().getMethod("callSync", Callable.class);
            AtomicBoolean executed = new AtomicBoolean();
            AtomicBoolean returnedNull = new AtomicBoolean();
            var primary = new java.util.concurrent.CountDownLatch(1);
            Runnable run = () -> {
                try {
                    if (!primary.await(2, TimeUnit.SECONDS)) return;
                    Object value = callSync.invoke(scheduler, (Callable<Boolean>) () -> {
                        executed.set(true);
                        return true;
                    });
                    returnedNull.set(value == null);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException(e);
                }
            };
            long before = pending(owner);
            scheduleAsync(scheduler, run);
            Bukkit.getScheduler().runTaskLater(this, () -> {
                primary.countDown();
                if (!await(() -> pending(owner) > before)) {
                    sender.sendMessage("ARTMAP_HANDOFF_FAILED callback never queued");
                    return;
                }
                Bukkit.dispatchCommand(sender, "plugman unload ArtMap");
                sender.sendMessage("ARTMAP_HANDOFF returnedNull=" + returnedNull.get() + " executed=" + executed.get());
            }, 1);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        return true;
    }

    private boolean databaseFixture(CommandSender sender, Plugin owner) {
        try {
            Object scheduler = owner.getClass().getMethod("getScheduler").invoke(owner);
            Object database = owner.getClass().getMethod("getArtDatabase").invoke(owner);
            var listArtists = database.getClass().getMethod("listArtists", UUID.class);
            scheduleAsync(scheduler, () -> {
                try {
                    listArtists.invoke(database, UUID.randomUUID());
                    getLogger().info("ARTMAP_DATABASE_FINISHED");
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException(e);
                }
            });
            Bukkit.getScheduler().runTaskLater(this, () -> {
                boolean busy = await(() -> Bukkit.getScheduler().getActiveWorkers().stream()
                        .filter(worker -> worker.getOwner() == owner)
                        .anyMatch(worker -> java.util.Arrays.stream(worker.getThread().getStackTrace())
                                .anyMatch(frame -> frame.getClassName().startsWith("org.sqlite."))));
                sender.sendMessage(busy ? "ARTMAP_DATABASE_BUSY" : "ARTMAP_DATABASE_NEVER_BUSY");
            }, 1);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        return true;
    }

    private static void scheduleAsync(Object scheduler, Runnable action) throws ReflectiveOperationException {
        var field = scheduler.getClass().getField("ASYNC");
        field.getType().getMethod("run", Runnable.class).invoke(field.get(scheduler), action);
    }

    private static long pending(Plugin owner) {
        return Bukkit.getScheduler().getPendingTasks().stream()
                .filter(task -> task.getOwner() == owner && task.isSync()).count();
    }

    private static boolean await(BooleanSupplier condition) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (System.nanoTime() < deadline) {
            if (condition.getAsBoolean()) return true;
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(2));
        }
        return false;
    }
}
