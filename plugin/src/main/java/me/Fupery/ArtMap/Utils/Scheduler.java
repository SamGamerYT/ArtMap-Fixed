package me.Fupery.ArtMap.Utils;

import me.Fupery.ArtMap.ArtMap;

import java.lang.reflect.Field;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.plugin.IllegalPluginAccessException;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

public class Scheduler {
    private static final ThreadLocal<Scheduler> WORKER = new ThreadLocal<>();
    private static final long DRAIN_NANOS = TimeUnit.SECONDS.toNanos(4);

    private final Object lifecycle = new Object();
    private final Set<FutureTask<?>> pending = new HashSet<>();
    private final ArtMap plugin;
    private int running;
    private volatile boolean stopped;

    public TaskScheduler SYNC = new Tasks(false);
    public TaskScheduler ASYNC = new Tasks(true);

    public Scheduler(ArtMap plugin) {
        this.plugin = plugin;
    }

    /** Keep legacy singleton lookups in worker code bound to the submitting instance. */
    public static ArtMap workerOwner() {
        Scheduler owner = WORKER.get();
        if (owner == null) return null;
        if (owner.stopped) throw new CancellationException("ArtMap is unloading");
        return owner.plugin;
    }

    private Runnable guarded(Runnable action, boolean async) {
        return () -> {
            if (!async) {
                // Bukkit delivers synchronous tasks and plugin disable on the primary thread.
                if (!stopped) action.run();
                return;
            }

            synchronized (lifecycle) {
                if (stopped) return;
                running++;
            }
            Scheduler previous = WORKER.get();
            WORKER.set(this);
            try {
                action.run();
            } catch (CancellationException e) {
                if (!stopped) throw e;
            } finally {
                if (previous == null) WORKER.remove();
                else WORKER.set(previous);
                synchronized (lifecycle) {
                    running--;
                    lifecycle.notifyAll();
                }
            }
        };
    }

    public void beginShutdown() {
        synchronized (lifecycle) {
            if (stopped) return;
            stopped = true;
            for (FutureTask<?> future : pending) future.cancel(false);
            pending.clear();
        }
        Bukkit.getScheduler().cancelTasks(plugin);
    }

    public void stop() {
        beginShutdown();
        if (!awaitWorkers()) {
            plugin.getLogger().severe("ArtMap workers exceeded the shutdown deadline.");
        }
    }

    public boolean awaitWorkers() {
        long deadline = System.nanoTime() + DRAIN_NANOS;
        boolean interrupted = false;
        try {
            synchronized (lifecycle) {
                // A worker may request shutdown, but cannot drain itself.
                if (WORKER.get() == this) return false;
                while (running > 0) {
                    long remaining = deadline - System.nanoTime();
                    if (remaining <= 0) return false;
                    try {
                        TimeUnit.NANOSECONDS.timedWait(lifecycle, remaining);
                    } catch (InterruptedException e) {
                        interrupted = true;
                    }
                }
                return true;
            }
        } finally {
            if (interrupted) Thread.currentThread().interrupt();
        }
    }

    private BukkitTask submit(Supplier<BukkitTask> registration) {
        synchronized (lifecycle) {
            if (stopped) return null;
            try {
                return registration.get();
            } catch (IllegalPluginAccessException | RejectedExecutionException e) {
                if (!stopped) plugin.getLogger().log(Level.FINE, "ArtMap task rejected", e);
                return null;
            }
        }
    }

    private final class Tasks implements TaskScheduler {
        private final boolean async;

        private Tasks(boolean async) {
            this.async = async;
        }

        @Override
        public BukkitTask run(Runnable runnable) {
            Runnable callback = guarded(runnable, async);
            return submit(() -> async ? Bukkit.getScheduler().runTaskAsynchronously(plugin, callback)
                    : Bukkit.getScheduler().runTask(plugin, callback));
        }

        @Override
        public BukkitTask runLater(Runnable runnable, int delay) {
            return runLater(runnable, (long) delay);
        }

        @Override
        public BukkitTask runLater(Runnable runnable, long delay) {
            Runnable callback = guarded(runnable, async);
            return submit(() -> async ? Bukkit.getScheduler().runTaskLaterAsynchronously(plugin, callback, delay)
                    : Bukkit.getScheduler().runTaskLater(plugin, callback, delay));
        }

        @Override
        public BukkitTask runTimer(Runnable runnable, int startDelay, int period) {
            Runnable callback = guarded(runnable, async);
            return submit(() -> async ? Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, callback, startDelay, period)
                    : Bukkit.getScheduler().runTaskTimer(plugin, callback, startDelay, period));
        }
    }

    public TaskHandler getTaskHandler(BukkitRunnable runnable) {
        return new TaskHandler(runnable);
    }

    public void runSafely(Runnable runnable) {
        if (Bukkit.isPrimaryThread()) guarded(runnable, false).run();
        else SYNC.run(runnable);
    }

    public <T> T callSync(Callable<T> callable) {
        if (Bukkit.isPrimaryThread()) {
            if (stopped) return null;
            try {
                return callable.call();
            } catch (Exception e) {
                plugin.getLogger().log(Level.SEVERE, "Error in sync call", e);
                return null;
            }
        }

        FutureTask<T> future = new FutureTask<>(callable);
        BukkitTask task = null;
        try {
            synchronized (lifecycle) {
                if (stopped) return null;
                pending.add(future);
                task = SYNC.run(future);
                if (task == null && !future.isDone()) future.cancel(false);
            }
            while (true) {
                try {
                    return future.get(50, TimeUnit.MILLISECONDS);
                } catch (TimeoutException e) {
                    // Bukkit has no cancellation callback for a task cancelled independently.
                    if (task != null && task.isCancelled()) future.cancel(false);
                }
            }
        } catch (CancellationException | IllegalPluginAccessException | RejectedExecutionException e) {
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (ExecutionException e) {
            plugin.getLogger().log(Level.SEVERE, "Error in sync call", e.getCause());
            return null;
        } finally {
            try {
                if (future.cancel(false) && task != null) task.cancel();
            } finally {
                synchronized (lifecycle) {
                    pending.remove(future);
                }
            }
        }
    }

    public interface TaskScheduler {
        BukkitTask run(Runnable runnable);
        BukkitTask runLater(Runnable runnable, int delay);

        default BukkitTask runLater(Runnable runnable, long delay) {
            return runLater(runnable, Math.toIntExact(delay));
        }

        BukkitTask runTimer(Runnable runnable, int startDelay, int period);
    }

    /** Schedules the guarded callback while retaining the caller's BukkitRunnable cancellation handle. */
    public class TaskHandler {
        private final BukkitRunnable runnable;

        private TaskHandler(BukkitRunnable runnable) {
            this.runnable = runnable;
        }

        private void schedule(Supplier<BukkitTask> registration) {
            synchronized (runnable) {
                try {
                    // Bukkit exposes no public way to bind a BukkitRunnable to a wrapped callback.
                    Field handle = BukkitRunnable.class.getDeclaredField("task");
                    handle.setAccessible(true);
                    if (handle.get(runnable) != null) throw new IllegalStateException("Already scheduled");
                    handle.set(runnable, registration.get());
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException("Cannot bind the guarded Bukkit task", e);
                }
            }
        }

        private void runBound() {
            synchronized (runnable) {
                if (runnable.isCancelled()) return;
            }
            runnable.run();
        }

        public void runLater(boolean async, int delay) {
            schedule(() -> (async ? ASYNC : SYNC).runLater(this::runBound, delay));
        }

        public void runTimer(boolean async, int startDelay, int period) {
            schedule(() -> (async ? ASYNC : SYNC).runTimer(this::runBound, startDelay, period));
        }
    }
}
