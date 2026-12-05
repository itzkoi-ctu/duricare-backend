package ctu.project.duricare.weather.service;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.support.HttpRequestWrapper;
import org.springframework.web.client.ResourceAccessException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Actual local sockets and the production default transport, never Open-Meteo. */
class WeatherTransportTest {
    @Test
    void stalledTlsHandshakeTimesOutAndClientWorkerReturns() throws Exception {
        var accepted = new CountDownLatch(1);
        var hello = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var peer = new AtomicReference<Socket>();
        var calls = new AtomicInteger();
        try (var server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            var pool = Executors.newFixedThreadPool(2);
            try {
                var listener = pool.submit(() -> {
                    try (var socket = server.accept()) {
                        peer.set(socket);
                        calls.incrementAndGet();
                        accepted.countDown();
                        socket.setSoTimeout(9000);
                        assertEquals(22, socket.getInputStream().read());
                        hello.countDown();
                        release.await(9, TimeUnit.SECONDS);
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                });
                var worker = new AtomicReference<Thread>();
                long start = System.nanoTime();
                var request = pool.submit(() -> {
                    worker.set(Thread.currentThread());
                    return assertThrows(ResourceAccessException.class,
                            () -> WeatherService.boundedRestTemplate().getForObject(
                                    "https://localhost:" + server.getLocalPort() + "/TEST-stalled-tls", Map.class));
                });
                assertTrue(accepted.await(2, TimeUnit.SECONDS));
                assertTrue(hello.await(2, TimeUnit.SECONDS));
                // Prove the stall is inside TLS handshake, not a delayed HTTP response.
                assertTrue(Arrays.stream(worker.get().getStackTrace()).anyMatch(
                        s -> s.getClassName().contains("SSLSocketImpl") && s.getMethodName().contains("Handshake")));
                var failure = request.get(8, TimeUnit.SECONDS);
                assertInstanceOf(SocketTimeoutException.class, failure.getMostSpecificCause());
                assertTrue(Duration.ofNanos(System.nanoTime() - start).toMillis() < 9000);
                assertEquals(1, calls.get());
                release.countDown();
                listener.get(2, TimeUnit.SECONDS);
            } finally {
                release.countDown();
                if (peer.get() != null) {
                    peer.get().close();
                }
                pool.shutdownNow();
                assertTrue(pool.awaitTermination(3, TimeUnit.SECONDS));
            }
        }
    }
    @Test
    void slowHttpUsesReadTimeoutNullFallbackAndRecoversWithoutApplicationRetry() throws Exception {
        var server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        var blocked = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var calls = new AtomicInteger();
        server.createContext("/weather", exchange -> {
            int n = calls.incrementAndGet();
            try {
                if (n == 1) {
                    blocked.countDown();
                    release.await(8, TimeUnit.SECONDS);
                }
                byte[] bytes = "{\"current\":{\"temperature_2m\":29.5}}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                exchange.close();
            }
        });
        server.start();
        var pool = Executors.newSingleThreadExecutor();
        try {
            var http = WeatherService.boundedRestTemplate();
            http.getInterceptors().add((r, b, e) -> e.execute(new HttpRequestWrapper(r) {
                @Override
                public URI getURI() {
                    return URI.create("http://localhost:" + server.getAddress().getPort() + "/weather");
                }
            }, b));
            var service = new WeatherService(http);
            var pending = pool.submit(() -> service.getForFarm(WeatherConcurrencyTest.farm(1)));
            assertTrue(blocked.await(2, TimeUnit.SECONDS));
            assertNull(pending.get(8, TimeUnit.SECONDS));
            assertEquals(1, calls.get());
            release.countDown();
            assertNotNull(service.getForFarm(WeatherConcurrencyTest.farm(1)));
            assertEquals(2, calls.get());
        } finally {
            release.countDown();
            server.stop(0);
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(3, TimeUnit.SECONDS));
        }
    }
}
