package me.Fupery.ArtMap.Utils;

import me.Fupery.ArtMap.ArtMap;
import me.Fupery.ArtMap.mocks.MockUtil;
import org.bukkit.Bukkit;
import org.bukkit.plugin.IllegalPluginAccessException;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SchedulerShutdownTest {
    private final List<Thread> threads = new ArrayList<>();
    private final LinkedBlockingQueue<Runnable> sync = new LinkedBlockingQueue<>();
    private final LinkedBlockingQueue<Runnable> async = new LinkedBlockingQueue<>();
    private ArtMap owner;
    private Scheduler scheduler;
    private BukkitTask task;
    private BukkitScheduler bukkit;

    @BeforeEach
    void setup() {
        new MockUtil().mockServer("1.21.11-R0.1-SNAPSHOT");
        owner = mock(ArtMap.class);
        scheduler = new Scheduler(owner);
        ArtMap.setInstance(owner);
        when(owner.getScheduler()).thenReturn(scheduler);
        when(owner.getLogger()).thenReturn(Logger.getLogger("ArtMap shutdown test"));
        when(Bukkit.getServer().isPrimaryThread()).thenReturn(false);
        task = mock(BukkitTask.class);
        bukkit = Bukkit.getScheduler();
        when(bukkit.runTask(eq(owner), any(Runnable.class))).thenAnswer(invocation -> {
            sync.add(invocation.getArgument(1));
            return task;
        });
        when(bukkit.runTaskAsynchronously(eq(owner), any(Runnable.class))).thenAnswer(invocation -> {
            async.add(invocation.getArgument(1));
            return task;
        });
    }

    @AfterEach
    void interruptRemainingThreads() throws InterruptedException {
        for (Thread thread : threads) thread.interrupt();
        for (Thread thread : threads) thread.join(2000);
        ArtMap.setInstance(null);
    }

    @Test
    void stopWakesWorkerWaitingForCancelledMainThreadTask() throws Exception {
        AtomicReference<String> result = new AtomicReference<>("waiting");
        AtomicBoolean executed = new AtomicBoolean();
        scheduler.ASYNC.run(() -> result.set(scheduler.callSync(() -> {
            executed.set(true);
            return "executed";
        })));
        Thread worker = start(next(async));
        Runnable queued = next(sync);

        // Bukkit removes the queued task without delivering the callback.
        Thread shutdown = start(scheduler::stop);
        shutdown.join(1500);
        assertFalse(shutdown.isAlive(), "shutdown deadlocked behind a cancelled main-thread task");
        worker.join(500);
        assertFalse(worker.isAlive());
        assertNull(result.get());
        queued.run();
        assertFalse(executed.get());
    }

    @Test
    void cancellationOutsideShutdownAndInterruptedWaiterReleaseTheirCallers() throws Exception {
        AtomicBoolean ran = new AtomicBoolean();
        Thread cancelled = start(() -> scheduler.callSync(() -> ran.getAndSet(true)));
        Runnable queued = next(sync);
        when(task.isCancelled()).thenReturn(true);
        cancelled.join(1000);
        assertFalse(cancelled.isAlive());
        queued.run();

        when(task.isCancelled()).thenReturn(false);
        AtomicBoolean interrupted = new AtomicBoolean();
        Thread waiter = start(() -> {
            scheduler.callSync(() -> ran.getAndSet(true));
            interrupted.set(Thread.currentThread().isInterrupted());
        });
        Runnable interruptedCallback = next(sync);
        waiter.interrupt();
        waiter.join(1000);
        assertFalse(waiter.isAlive());
        assertTrue(interrupted.get());
        interruptedCallback.run();
        assertFalse(ran.get());
        verify(task).cancel();
    }

    @Test
    void shutdownRejectsAllNewWorkWhileDrainingMultipleWaiters() throws Exception {
        CountDownLatch cancelled = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        doAnswer(invocation -> {
            cancelled.countDown();
            await(release);
            return null;
        }).when(bukkit).cancelTasks(owner);
        AtomicBoolean ran = new AtomicBoolean();
        for (int index = 0; index < 4; index++) {
            scheduler.ASYNC.run(() -> scheduler.callSync(() -> ran.getAndSet(true)));
            start(next(async));
            next(sync);
        }

        Thread stop = start(scheduler::stop);
        try {
            assertTrue(cancelled.await(2, TimeUnit.SECONDS));
            Runnable action = () -> ran.set(true);
            assertNull(scheduler.SYNC.run(action));
            assertNull(scheduler.SYNC.runLater(action, 1));
            assertNull(scheduler.SYNC.runTimer(action, 1, 1));
            assertNull(scheduler.ASYNC.run(action));
            assertNull(scheduler.ASYNC.runLater(action, 1));
            assertNull(scheduler.ASYNC.runTimer(action, 1, 1));
            scheduler.runSafely(action);
            assertNull(scheduler.callSync(() -> ran.getAndSet(true)));
            assertFalse(ran.get());
            assertTrue(async.isEmpty());
            assertTrue(sync.isEmpty());
        } finally {
            release.countDown();
        }
        stop.join(1000);
        assertFalse(stop.isAlive());
    }

    @Test
    void bukkitRejectionCompletesHandoffAndCallableExceptionsReleaseWaiter() throws Exception {
        AtomicReference<String> result = new AtomicReference<>("waiting");
        when(bukkit.runTask(eq(owner), any(Runnable.class)))
                .thenThrow(new IllegalPluginAccessException("disabled"));
        assertNull(scheduler.callSync(() -> "unexpected"));
        doAnswer(invocation -> {
            sync.add(invocation.getArgument(1));
            return task;
        }).when(bukkit).runTask(eq(owner), any(Runnable.class));
        Thread worker = start(() -> result.set(scheduler.callSync(() -> {
            throw new IllegalStateException("callable fixture");
        })));
        next(sync).run();
        worker.join(1000);
        assertFalse(worker.isAlive());
        assertNull(result.get());
    }

    @Test
    void delayedAndRepeatingCallbacksCannotReachReplacementInstance() {
        when(bukkit.runTaskLater(eq(owner), any(Runnable.class), anyLong()))
                .thenAnswer(invocation -> { sync.add(invocation.getArgument(1)); return task; });
        when(bukkit.runTaskTimerAsynchronously(eq(owner), any(Runnable.class), anyLong(), anyLong()))
                .thenAnswer(invocation -> { async.add(invocation.getArgument(1)); return task; });
        BukkitRunnable delayed = mock(BukkitRunnable.class);
        BukkitRunnable repeating = mock(BukkitRunnable.class);
        scheduler.getTaskHandler(delayed).runLater(false, 10);
        scheduler.getTaskHandler(repeating).runTimer(true, 1, 1);
        scheduler.stop();
        ArtMap.setInstance(mock(ArtMap.class));
        assertNotNull(sync.peek());
        assertNotNull(async.peek());
        sync.remove().run();
        Runnable callback = async.remove();
        callback.run();
        callback.run();
        verifyNoInteractions(delayed, repeating);
    }

    @Test
    void disablingPartiallyInitializedPluginClearsCurrentInstance(
            @org.junit.jupiter.api.io.TempDir java.io.File folder) throws ReflectiveOperationException {
        var loader = new org.bukkit.plugin.java.JavaPluginLoader(Bukkit.getServer());
        var description = new org.bukkit.plugin.PluginDescriptionFile("ArtMap", "test", ArtMap.class.getName());
        ArtMap partial = new ArtMap(loader, description, folder, null);
        var schedulerField = ArtMap.class.getDeclaredField("scheduler");
        schedulerField.setAccessible(true);
        var partialScheduler = new Scheduler(partial);
        schedulerField.set(partial, partialScheduler);
        ArtMap.setInstance(partial);
        assertDoesNotThrow(partial::onDisable);
        verify(bukkit).cancelTasks(partial);
        assertNull(partialScheduler.ASYNC.run(() -> fail("disabled scheduler executed work")));
        assertNull(ArtMap.instance());
    }

    private Runnable next(LinkedBlockingQueue<Runnable> queue) throws InterruptedException {
        Runnable callback = queue.poll(2, TimeUnit.SECONDS);
        assertNotNull(callback, "task never registered");
        return callback;
    }

    private static void await(CountDownLatch latch) {
        try {
            assertTrue(latch.await(2, TimeUnit.SECONDS));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private Thread start(Runnable action) {
        Thread thread = new Thread(action, "scheduler-regression");
        thread.setDaemon(true);
        threads.add(thread);
        thread.start();
        return thread;
    }
}
