package me.Fupery.ArtMap.Heads;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import org.bukkit.Bukkit;
import org.mockito.ArgumentCaptor;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import me.Fupery.ArtMap.ArtMap;
import me.Fupery.ArtMap.mocks.PluginTestSupport;

class HeadsCacheShutdownTest extends PluginTestSupport {
    @BeforeAll static void setup() throws Exception { bootstrap(); }
    @Test void lateFetchDoesNotDereferenceClearedSingleton() {
        ArtMap owner=ArtMap.instance();
        HeadsCache cache=new HeadsCache(owner,false);
        ArtMap.setInstance(null);
        try {
            assertDoesNotThrow(()->cache.updateCache(UUID.randomUUID()));
        } finally {
            ArtMap.setInstance(owner);
        }
    }

    @Test void cancelledPendingPrefetchNeverTouchesClosedDatabase() {
        ArtMap owner=ArtMap.instance();
        clearInvocations(Bukkit.getScheduler());
        HeadsCache cache=new HeadsCache(owner,true);
        ArgumentCaptor<Runnable> task=ArgumentCaptor.forClass(Runnable.class);
        verify(Bukkit.getScheduler()).runTaskLaterAsynchronously(eq(owner),task.capture(),anyLong());
        cache.stop();
        clearInvocations(owner);
        ArtMap.setInstance(null);
        try {
            assertDoesNotThrow(task.getValue()::run);
            verify(owner,never()).getArtDatabase();
        } finally { ArtMap.setInstance(owner); }
    }

    @Test void stopWakesAnInFlightPrefetch() throws Exception {
        ArtMap owner=ArtMap.instance();
        var original=owner.getArtDatabase();
        var database=mock(me.Fupery.ArtMap.IO.Database.Database.class);
        when(owner.getArtDatabase()).thenReturn(database);
        when(database.listArtists(any(UUID.class))).thenReturn(java.util.List.of(UUID.randomUUID()));
        var entered=new java.util.concurrent.CountDownLatch(1);
        clearInvocations(Bukkit.getScheduler());
        HeadsCache cache=new HeadsCache(owner,true) {
            @Override protected me.Fupery.ArtMap.api.Compatability.IHeadsRetriever.HeadCacheResponeType updateTexture(UUID id) {
                entered.countDown();
                try { new java.util.concurrent.CountDownLatch(1).await(); }
                catch (InterruptedException done) { Thread.currentThread().interrupt(); }
                return me.Fupery.ArtMap.api.Compatability.IHeadsRetriever.HeadCacheResponeType.NONE;
            }
        };
        ArgumentCaptor<Runnable> task=ArgumentCaptor.forClass(Runnable.class);
        verify(Bukkit.getScheduler()).runTaskLaterAsynchronously(eq(owner),task.capture(),anyLong());
        Thread worker=new Thread(task.getValue(),"head-shutdown-test");
        worker.setDaemon(true);
        try {
            worker.start();
            assertTrue(entered.await(2,java.util.concurrent.TimeUnit.SECONDS));
            cache.stop(); worker.join(1000);
            assertFalse(worker.isAlive(),"shutdown must not wait through the prefetch backoff");
        } finally {
            cache.stop(); worker.join(1000); when(owner.getArtDatabase()).thenReturn(original);
        }
    }
}
