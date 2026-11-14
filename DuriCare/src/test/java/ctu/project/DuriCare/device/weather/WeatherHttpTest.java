package ctu.project.DuriCare.device.weather;

import com.sun.net.httpserver.*;
import org.junit.jupiter.api.*;
import java.net.*;
import java.time.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.junit.jupiter.api.Assertions.*;
import static ctu.project.DuriCare.device.weather.WeatherTypes.*;

class WeatherHttpTest {
    HttpServer server;ExecutorService executor;URI endpoint;
    final Clock clock=Clock.fixed(Instant.parse("2026-11-14T12:00:00Z"),ZoneOffset.UTC);
    final Location location=new Location(UUID.randomUUID(),1,1,10,105,true);
    final Window window=new Window(Instant.parse("2026-11-01T00:00:00Z"),Instant.parse("2026-11-08T00:00:00Z"));
    @BeforeEach void setup()throws Exception{server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);executor=Executors.newCachedThreadPool();server.setExecutor(executor);endpoint=URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/fixture");}
    @AfterEach void close(){server.stop(0);executor.shutdownNow();}
    WeatherHttpClient client(){return new WeatherHttpClient(WeatherHttpClient.bounded(clock),clock,endpoint,endpoint);}
    @Test void actualHttpUsesReadAheadAndReceiptTimeNotIssueTime()throws Exception{
        byte[] body=Files.readAllBytes(Path.of("docs/weather-001/c0-v2/fixtures/era5-synthetic.json"));var query=new AtomicReference<String>();
        server.createContext("/fixture",x->{query.set(x.getRequestURI().getRawQuery());x.sendResponseHeaders(200,body.length);x.getResponseBody().write(body);x.close();});server.start();
        var response=client().fetch(Dataset.OPEN_METEO_ERA5_V1,location,window);assertEquals(clock.instant(),response.fetchedAt());assertTrue(query.get().contains("start_date=2026-11-01"));assertTrue(query.get().contains("end_date=2026-11-08"));
        var batch=new WeatherAdapter().parse(response.body(),Dataset.OPEN_METEO_ERA5_V1,location,window,response.startedAt(),response.fetchedAt()).get(0);assertTrue(batch.complete());assertEquals(168,batch.points().stream().filter(p->p.variable()==Variable.precipitation).count());
    }
    @Test void statusesAndRetryAfterAreBoundedWithoutReadingErrorBody()throws Exception{
        var status=new AtomicInteger(429);var calls=new AtomicInteger();server.createContext("/fixture",x->{calls.incrementAndGet();x.getResponseHeaders().add("Retry-After","999999");x.sendResponseHeaders(status.get(),WeatherAdapter.MAX_BYTES*3L);x.close();});server.start();
        for(int code:new int[]{429,502,503,504,400,401,404,500}){status.set(code);var f=assertThrows(WeatherHttpClient.Failure.class,()->client().fetch(Dataset.OPEN_METEO_ERA5_V1,location,window));assertEquals(Set.of(429,502,503,504).contains(code),f.retry);assertEquals(60,f.retryAfter);assertFalse(f.getMessage().contains("http"));}assertEquals(8,calls.get());
    }
    @Test void oversizeSuccessBodyIsRejectedBeforeParsing()throws Exception{
        server.createContext("/fixture",x->{x.sendResponseHeaders(200,WeatherAdapter.MAX_BYTES+1L);x.close();});server.start();var f=assertThrows(WeatherHttpClient.Failure.class,()->client().fetch(Dataset.OPEN_METEO_ERA5_V1,location,window));assertFalse(f.retry);assertEquals("INVALID_PAYLOAD",f.code);
    }
    @Test void realReadTimeoutIsFiveSecondsAndOnlyOneRequest()throws Exception{
        var calls=new AtomicInteger();server.createContext("/fixture",x->{calls.incrementAndGet();try{Thread.sleep(8000);x.sendResponseHeaders(200,2);x.getResponseBody().write("{}".getBytes());}catch(Exception ignored){}finally{x.close();}});server.start();
        long start=System.nanoTime();var f=assertThrows(WeatherHttpClient.Failure.class,()->client().fetch(Dataset.OPEN_METEO_ERA5_V1,location,window));long ms=TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start);assertTrue(f.retry);assertEquals("TRANSPORT_TIMEOUT",f.code);assertTrue(ms>=4500&&ms<7500,"elapsed="+ms);assertEquals(1,calls.get());
    }
    @Test void retryAfterDatesUseInjectedClockAndCapAtSixty(){assertEquals(60,WeatherHttpClient.retryAfter("Sat, 14 Nov 2026 12:05:00 GMT",clock.instant()));assertEquals(0,WeatherHttpClient.retryAfter("Sat, 14 Nov 2026 11:59:00 GMT",clock.instant()));assertNull(WeatherHttpClient.retryAfter("nonsense",clock.instant()));}
}
