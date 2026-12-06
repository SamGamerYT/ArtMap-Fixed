package me.Fupery.ArtMap.Utils;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.logging.Logger;

import org.bukkit.scheduler.BukkitTask;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import me.Fupery.ArtMap.ArtMap;
import me.Fupery.ArtMap.mocks.MockUtil;

public class SchedulerSyncTest {

    private Scheduler scheduler;

    @Before
    public void setup() {
        MockUtil mocks = new MockUtil();
        mocks.mockServer("1.21.11-R0.1-SNAPSHOT");

        ArtMap plugin = mock(ArtMap.class);
        scheduler = new Scheduler(plugin);
        scheduler.SYNC = new Scheduler.TaskScheduler() {
            @Override
            public BukkitTask run(Runnable runnable) {
                runnable.run();
                return null;
            }

            @Override
            public BukkitTask runLater(Runnable runnable, int delay) {
                runnable.run();
                return null;
            }

            @Override
            public BukkitTask runTimer(Runnable runnable, int startDelay, int period) {
                runnable.run();
                return null;
            }
        };
        when(plugin.getScheduler()).thenReturn(scheduler);
        when(plugin.getLogger()).thenReturn(Logger.getLogger("SchedulerTest"));
        ArtMap.setInstance(plugin);
    }

    @Test
    public void test_callSync_completes_from_async_thread() {
        Assert.assertEquals("done", scheduler.callSync(() -> "done"));
    }

    @Test
    public void test_callSync_completes_when_callable_throws() {
        Assert.assertNull(scheduler.callSync(() -> {
            throw new IllegalStateException("boom");
        }));
    }
}
