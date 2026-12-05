package ctu.project.duricare.telemetry.iotlab;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.iotlab.client.IotLabClient;
import ctu.project.duricare.telemetry.iotlab.config.IotLabProperties;
import ctu.project.duricare.telemetry.iotlab.entity.IotLabMappingProgress;
import ctu.project.duricare.telemetry.iotlab.entity.IotLabStreamMapping;
import ctu.project.duricare.telemetry.iotlab.repository.IotLabMappingProgressRepository;

final class IotLabTestSupport {
    static final Instant NOW = Instant.parse("2026-10-11T12:00:00Z");

    static IotLabMappingProgressRepository progressRepository(Map<Long, IotLabMappingProgress> store) {
        var repo = Mockito.mock(IotLabMappingProgressRepository.class);
        Mockito.when(repo.findAllById(ArgumentMatchers.any())).thenAnswer(call -> {
            var result = new ArrayList<IotLabMappingProgress>();
            for (Long id : (Iterable<Long>) call.getArgument(0)) {
                if (store.containsKey(id)) {
                    result.add(store.get(id));
                }
            }
            return result;
        });
        Mockito.when(repo.findById(ArgumentMatchers.anyLong()))
                .thenAnswer(call -> Optional.ofNullable(store.get(call.getArgument(0))));
        Mockito.when(repo.saveAndFlush(ArgumentMatchers.any())).thenAnswer(call -> {
            IotLabMappingProgress value = call.getArgument(0);
            store.put(value.getMappingId(), value);
            return value;
        });
        return repo;
    }

    static class MutableClock extends Clock {
        Instant now = NOW;

        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        public Clock withZone(ZoneId zone) {
            return this;
        }

        public Instant instant() {
            return now;
        }
    }

    static class Server implements AutoCloseable {
        final HttpServer server;
        final ExecutorService workers = Executors.newCachedThreadPool(r -> {
            var thread = new Thread(r);
            thread.setDaemon(true);
            return thread;
        });

        Server() throws Exception {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.setExecutor(workers);
            server.start();
        }

        String base() {
            return "http://127.0.0.1:" + server.getAddress().getPort();
        }

        void route(String path, HttpHandler handler) {
            server.createContext(path, handler);
        }

        public void close() {
            server.stop(0);
            workers.shutdownNow();
        }
    }

    static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (var output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }

    static IotLabProperties properties(String base) {
        var p = new IotLabProperties();
        p.setEnabled(true);
        p.setAuthUrl(base + "/token");
        p.setApiUrl(base);
        p.setUsername("TEST-user");
        p.setPassword("TEST-password&=+ unicode");
        return p;
    }

    static IotLabClient client(IotLabProperties p, Clock clock) {
        return new IotLabClient(p, HttpClient.newBuilder().connectTimeout(p.getConnectTimeout()).build(),
                JsonMapper.builder().build(), clock);
    }

    static IotLabStreamMapping mapping(long stream) {
        var m = new IotLabStreamMapping();
        m.setId(stream);
        m.setStreamId(stream);
        m.setStationId(22L);
        m.setZone(Zone.builder().id(1L).code("TEST-IOTLAB").build());
        m.setSensorType(SensorType.TEMPERATURE);
        m.setExpectedSensorId(1L);
        m.setExpectedUnit("°C");
        m.setEnabled(true);
        return m;
    }

    static IotLabClient.Observation row(String id, String result, Instant time) {
        return new IotLabClient.Observation("104", id, result, time + "[UTC]");
    }
}
