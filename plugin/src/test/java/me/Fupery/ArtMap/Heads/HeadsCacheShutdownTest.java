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
    private me.Fupery.ArtMap.Utils.Scheduler originalScheduler;

    @org.junit.jupiter.api.BeforeEach
    void useTrackedScheduler() {
        ArtMap owner = ArtMap.instance();
        originalScheduler = owner.getScheduler();
        when(owner.getScheduler()).thenReturn(new me.Fupery.ArtMap.Utils.Scheduler(owner));
    }

    @org.junit.jupiter.api.AfterEach
    void restoreScheduler() {
        when(ArtMap.instance().getScheduler()).thenReturn(originalScheduler);
    }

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

    @Test void aStalledResponseBodyIsDisconnectedAndCannotUpdateTheCache() throws Exception {
        ArtMap owner = ArtMap.instance();
        var original = owner.getArtDatabase();
        var database = mock(me.Fupery.ArtMap.IO.Database.Database.class);
        UUID artist = UUID.randomUUID();
        when(owner.getArtDatabase()).thenReturn(database);
        when(database.listArtists(any(UUID.class))).thenReturn(java.util.List.of(artist));
        configOverriding(java.util.Map.of("HEAD_FETCH_MOJANG", true, "HEAD_PREFETCH_DELAY", 0L));
        clearInvocations(Bukkit.getScheduler());

        try (var server = new java.net.ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1"))) {
            server.setSoTimeout(3000);
            var endpoint = java.net.URI.create("http://127.0.0.1:" + server.getLocalPort() + "/");
            HeadsCache cache = new HeadsCache(owner, true, endpoint);
            ArgumentCaptor<Runnable> task = ArgumentCaptor.forClass(Runnable.class);
            verify(Bukkit.getScheduler()).runTaskLaterAsynchronously(eq(owner), task.capture(), anyLong());
            Thread worker = new Thread(task.getValue(), "head-http-body-test");
            worker.setDaemon(true);
            worker.start();
            try (var socket = server.accept()) {
                socket.setSoTimeout(2000);
                var request = new java.io.BufferedReader(new java.io.InputStreamReader(socket.getInputStream()));
                assertTrue(request.readLine().startsWith("GET /"));
                for (String header; (header = request.readLine()) != null && !header.isEmpty();) {
                    // Consume the request headers before sending an incomplete response.
                }
                socket.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Length: 100\r\n\r\n{")
                        .getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                socket.getOutputStream().flush();
                cache.stop();
                worker.join(1500);
                assertFalse(worker.isAlive(), "prefetch survived cancellation");
                try {
                    assertEquals(-1, request.read(), "cancellation must close the HTTP exchange");
                } catch (java.net.SocketException reset) {
                    assertTrue(reset.getMessage().toLowerCase(java.util.Locale.ROOT).contains("reset"),
                            "only an abortive TCP close also proves disconnection");
                }
                assertFalse(cache.isHeadCached(artist));
            } finally {
                cache.stop();
                worker.join(2000);
            }
        } finally {
            when(owner.getArtDatabase()).thenReturn(original);
        }
    }
}
