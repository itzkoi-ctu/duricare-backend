package ctu.project.DuriCare.device.weather;

import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;
import static ctu.project.DuriCare.device.weather.WeatherTypes.*;

class WeatherWriteFailureTest {
    @Test void transactionTimeoutRetainsLeaseRecoveryWithoutFalseInvalidPayload(){
        var jobs=mock(WeatherJobRepository.class);
        var from=Instant.parse("2026-11-01T00:00:00Z");var now=Instant.parse("2026-11-15T00:00:00Z");
        var location=new Location(UUID.randomUUID(),4,1,10,105,true);
        var lease=new WeatherJobRepository.Lease(UUID.randomUUID(),1,UUID.randomUUID(),1,1,0,1,UUID.randomUUID(),location,Dataset.OPEN_METEO_ERA5_V1,"BACKFILL",new Window(from,from.plusSeconds(86400)));
        when(jobs.claim(false,true)).thenReturn(lease);
        byte[] body;
        try{body=java.nio.file.Files.readAllBytes(java.nio.file.Path.of("docs/weather-001/c0-v2/fixtures/era5-one-day.json"));}catch(java.io.IOException e){throw new AssertionError(e);}
        final byte[] valid=body;
        var client=new WeatherHttpClient(Clock.fixed(now,ZoneOffset.UTC)){
            @Override public Response fetch(Dataset d,Location l,Window w){return new Response(valid,now,now.plusMillis(1));}
        };
        when(jobs.complete(eq(lease),anyList(),anyInt())).thenThrow(new org.springframework.transaction.TransactionTimedOutException("TEST_ONLY"));
        try(var worker=new WeatherWorker(new WeatherSettings(true,false,true,false),jobs,client,Clock.fixed(now,ZoneOffset.UTC))){assertTrue(worker.processOne());}
        verify(jobs).complete(eq(lease),anyList(),anyInt());verify(jobs,never()).failed(any(),anyString(),anyBoolean(),any());
    }
}
