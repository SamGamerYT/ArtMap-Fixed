package me.Fupery.ArtMap.Utils;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.bukkit.Bukkit;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import me.Fupery.ArtMap.ArtMap;
import me.Fupery.ArtMap.mocks.PluginTestSupport;

/** The thin wrapper over Bukkit's scheduler: every call lands on the right Bukkit method with the plugin. */
public class SchedulerTest extends PluginTestSupport {

    private Scheduler scheduler;
    private BukkitScheduler bukkit;
    private final Runnable task = () -> {};

    @BeforeAll
    public static void setup() throws Exception {
        bootstrap();
    }

    @BeforeEach
    public void fresh() {
        scheduler = new Scheduler(ArtMap.instance());
        bukkit = Bukkit.getScheduler();
        clearInvocations(bukkit); // shared mock
    }

    @Test
    @DisplayName("SYNC schedules on the main thread with the given delays")
    public void syncVariants() {
        scheduler.SYNC.run(task);
        verify(bukkit).runTask(eq(ArtMap.instance()), any(Runnable.class));
        scheduler.SYNC.runLater(task, 7);
        verify(bukkit).runTaskLater(eq(ArtMap.instance()), any(Runnable.class), eq(7L));
        scheduler.SYNC.runTimer(task, 2, 9);
        verify(bukkit).runTaskTimer(eq(ArtMap.instance()), any(Runnable.class), eq(2L), eq(9L));
    }

    @Test
    @DisplayName("ASYNC schedules off the main thread with the given delays")
    public void asyncVariants() {
        scheduler.ASYNC.run(task);
        verify(bukkit).runTaskAsynchronously(org.mockito.ArgumentMatchers.eq(ArtMap.instance()), org.mockito.ArgumentMatchers.any(Runnable.class));
        scheduler.ASYNC.runLater(task, 7);
        verify(bukkit).runTaskLaterAsynchronously(org.mockito.ArgumentMatchers.eq(ArtMap.instance()), org.mockito.ArgumentMatchers.any(Runnable.class), org.mockito.ArgumentMatchers.eq(7L));
        scheduler.ASYNC.runTimer(task, 2, 9);
        verify(bukkit).runTaskTimerAsynchronously(org.mockito.ArgumentMatchers.eq(ArtMap.instance()), org.mockito.ArgumentMatchers.any(Runnable.class), org.mockito.ArgumentMatchers.eq(2L), org.mockito.ArgumentMatchers.eq(9L));
    }

    @Test
    public void cancelledCallbackCannotRunAfterStop() {
        var callback = org.mockito.ArgumentCaptor.forClass(Runnable.class);
        Runnable action = org.mockito.Mockito.mock(Runnable.class);
        scheduler.ASYNC.run(action);
        verify(bukkit).runTaskAsynchronously(org.mockito.ArgumentMatchers.eq(ArtMap.instance()), callback.capture());

        scheduler.stop();
        callback.getValue().run();

        org.mockito.Mockito.verifyNoInteractions(action);
        verify(bukkit).cancelTasks(ArtMap.instance());
    }

    @Test
    @DisplayName("runSafely runs inline on the main thread and schedules from any other")
    public void runSafely() {
        boolean[] ran = { false };
        Runnable mark = () -> ran[0] = true;
        when(Bukkit.getServer().isPrimaryThread()).thenReturn(true);
        scheduler.runSafely(mark);
        org.junit.jupiter.api.Assertions.assertTrue(ran[0]);
        verify(bukkit, never()).runTask(any(), any(Runnable.class));

        ran[0] = false;
        when(Bukkit.getServer().isPrimaryThread()).thenReturn(false);
        scheduler.runSafely(mark);
        org.junit.jupiter.api.Assertions.assertFalse(ran[0], "off the main thread the task is handed to the scheduler");
        verify(bukkit).runTask(eq(ArtMap.instance()), any(Runnable.class));
        when(Bukkit.getServer().isPrimaryThread()).thenReturn(true);
    }

    @Test
    @DisplayName("a task handler delays its BukkitRunnable on the requested thread")
    public void taskHandlerDelays() {
        var syncTask = mock(org.bukkit.scheduler.BukkitTask.class);
        var asyncTask = mock(org.bukkit.scheduler.BukkitTask.class);
        when(syncTask.getTaskId()).thenReturn(301);
        when(asyncTask.getTaskId()).thenReturn(302);
        when(bukkit.runTaskLater(eq(ArtMap.instance()), any(Runnable.class), eq(300L))).thenReturn(syncTask);
        when(bukkit.runTaskLaterAsynchronously(eq(ArtMap.instance()), any(Runnable.class), eq(40L))).thenReturn(asyncTask);
        BukkitRunnable sync = new BukkitRunnable() { public void run() {} };
        BukkitRunnable async = new BukkitRunnable() { public void run() {} };
        scheduler.getTaskHandler(sync).runLater(false, 300);
        scheduler.getTaskHandler(async).runLater(true, 40);
        org.junit.jupiter.api.Assertions.assertEquals(301, sync.getTaskId());
        org.junit.jupiter.api.Assertions.assertEquals(302, async.getTaskId());
        sync.cancel();
        verify(bukkit).cancelTask(301);
    }
}
