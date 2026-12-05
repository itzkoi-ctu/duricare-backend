package ctu.project.duricare.weather.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestTemplate;

import ctu.project.duricare.farm.entity.Farm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WeatherConcurrencyTest {
    static Farm farm(long id) {
        return Farm.builder().id(id).latitude(10.0).longitude(105.0).build();
    }
    static Map<String, Object> response() {
        return Map.of("current", Map.of("temperature_2m", 29.0), "daily",
                Map.of("precipitation_sum", List.of(1.2, 2.3)));
    }
    @Test
    void sameFarmCoalescesWithoutBlockingOtherFarm() throws Exception {
        var http = mock(RestTemplate.class);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var count = new AtomicInteger();
        when(http.getForObject(anyString(), eq(Map.class))).thenAnswer(i -> {
            if (count.incrementAndGet() == 1) {
                entered.countDown();
                assertTrue(release.await(8, TimeUnit.SECONDS));
            }
            return response();
        });
        var service = new WeatherService(http);
        var pool = Executors.newFixedThreadPool(6);
        try {
            var first = pool.submit(() -> service.getForFarm(farm(1)));
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            var followers = new ArrayList<Future<?>>();
            for (int n = 0; n < 4; n++) {
                followers.add(pool.submit(() -> service.getForFarm(farm(1))));
            }
            var other = pool.submit(() -> service.getForFarm(farm(2)));
            assertNotNull(other.get(2, TimeUnit.SECONDS));
            for (var f : followers) {
                assertNull(f.get(4, TimeUnit.SECONDS));
            } // bounded wait; owner remains blocked
            assertEquals(2, count.get());
            release.countDown();
            var result = first.get(2, TimeUnit.SECONDS);
            assertNotNull(result);
            assertSame(result, service.getForFarm(farm(1)));
            assertEquals(2, count.get());
        } finally {
            release.countDown();
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(3, TimeUnit.SECONDS));
        }
    }
    @Test
    void failureReleasesFlightAndNextCallCanRecover() {
        var http = mock(RestTemplate.class);
        when(http.getForObject(anyString(), eq(Map.class))).thenThrow(new IllegalStateException("TEST failure"))
                .thenReturn(response());
        var service = new WeatherService(http);
        assertNull(service.getForFarm(farm(1)));
        assertNotNull(service.getForFarm(farm(1)));
        verify(http, times(2)).getForObject(anyString(), eq(Map.class));
    }
    @Test
    void malformedFieldsDoNotFabricateZeroRainOrNewTimestamp() {
        var http = mock(RestTemplate.class);
        when(http.getForObject(anyString(), eq(Map.class)))
                .thenReturn(Map.of("daily", Map.of("precipitation_sum", List.of("bad", "data"))));
        assertNull(new WeatherService(http).getForFarm(farm(1)));
    }
    @Test
    void coordinateEditDoesNotReuseOldCache() {
        var http = mock(RestTemplate.class);
        when(http.getForObject(anyString(), eq(Map.class))).thenReturn(response())
                .thenThrow(new IllegalStateException("TEST down"));
        var service = new WeatherService(http);
        var f = farm(1);
        assertNotNull(service.getForFarm(f));
        f.setLatitude(11.0);
        assertNull(service.getForFarm(f));
        verify(http, times(2)).getForObject(anyString(), eq(Map.class));
    }
    @Test
    void coordinateEditDuringFlightNeverReceivesOldLocationResult() throws Exception {
        var http = mock(RestTemplate.class);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(http.getForObject(anyString(), eq(Map.class))).thenAnswer(i -> {
            entered.countDown();
            assertTrue(release.await(5, TimeUnit.SECONDS));
            return response();
        });
        var service = new WeatherService(http);
        var pool = Executors.newSingleThreadExecutor();
        try {
            var old = pool.submit(() -> service.getForFarm(farm(1)));
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            var edited = farm(1);
            edited.setLatitude(11.0);
            assertNull(service.getForFarm(edited));
            verify(http, times(1)).getForObject(anyString(), eq(Map.class));
            release.countDown();
            assertNotNull(old.get(2, TimeUnit.SECONDS));
            assertNotNull(service.getForFarm(edited));
            verify(http, times(2)).getForObject(anyString(), eq(Map.class));
        } finally {
            release.countDown();
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(3, TimeUnit.SECONDS));
        }
    }
    @Test
    void crossFarmOverloadIsBoundedWithoutQueueAndSlotsRecover() throws Exception {
        var http = mock(RestTemplate.class);
        var entered = new CountDownLatch(WeatherService.MAX_CONCURRENT_FETCHES);
        var release = new CountDownLatch(1);
        when(http.getForObject(anyString(), eq(Map.class))).thenAnswer(i -> {
            entered.countDown();
            assertTrue(release.await(6, TimeUnit.SECONDS));
            return response();
        });
        var service = new WeatherService(http);
        var pool = Executors.newFixedThreadPool(WeatherService.MAX_CONCURRENT_FETCHES);
        var futures = new ArrayList<Future<?>>();
        try {
            for (int n = 0; n < WeatherService.MAX_CONCURRENT_FETCHES; n++) {
                long id = n + 1;
                futures.add(pool.submit(() -> service.getForFarm(farm(id))));
            }
            assertTrue(entered.await(3, TimeUnit.SECONDS));
            assertNull(service.getForFarm(farm(99)));
            verify(http, times(8)).getForObject(anyString(), eq(Map.class));
            release.countDown();
            for (var f : futures) {
                assertNotNull(f.get(2, TimeUnit.SECONDS));
            }
            assertNotNull(service.getForFarm(farm(99)));
        } finally {
            release.countDown();
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(3, TimeUnit.SECONDS));
        }
    }
}
