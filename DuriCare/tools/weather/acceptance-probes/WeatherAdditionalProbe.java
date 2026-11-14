package ctu.project.DuriCare.device.weather;

import java.util.*;
import java.time.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static ctu.project.DuriCare.device.weather.WeatherTypes.*;

/** Additional named local acceptance probes; reported separately from Maven XML. */
public class WeatherAdditionalProbe {
 static void pass(String name){System.out.println("PROBE_PASS "+name);}
 public static void main(String[] args)throws Exception{
  capacity();resultBounds();invalidCoordinates();closedFlight();
 }
 static WeatherCursor cursor(){return new WeatherCursor(org.mockito.Mockito.mock(ctu.project.DuriCare.auth.JwtService.class));}
 static void capacity()throws Exception{
  try(var f=new WeatherTestDatabase()){
   var repo=new WeatherAcquisitionRepository(f.db);var queries=new WeatherQueryRepository(f.db);var snapshots=new WeatherQuerySnapshots(f.db,queries,cursor());
   for(int farm=0;farm<5;farm++){
    long id=f.farm();var loc=f.db.tx(()->repo.currentLocation(id,true));
    for(int actor=0;actor<5;actor++){final String who="USER:"+(101+id*10+actor);for(int count=0;count<4;count++)f.db.tx(()->snapshots.create(who,loc,"HISTORY","a".repeat(64),f.db.now(),queries.historyQuery(loc,Kind.REANALYSIS,new Window(Instant.parse("2026-11-01T00:00:00Z"),Instant.parse("2026-11-02T00:00:00Z")),Set.of(Variable.precipitation),f.db.now(),3001)));}
    // Farm quota must refuse an additional actor without evicting existing rows.
    if(farm==0){var e=assertThrows(WeatherFailure.class,()->f.db.tx(()->snapshots.create("USER:9999",loc,"HISTORY","a".repeat(64),f.db.now(),new WeatherQueryRepository.Query("SELECT NULL::uuid value_id,NULL::uuid capture_id,NULL::timestamptz interval_end,NULL::text variable WHERE false",List.of()))));assertEquals(429,e.status());pass("snapshot-farm20-no-unexpired-eviction");}
   }
   assertEquals(100,f.db.jdbc.queryForObject("SELECT count(*) FROM "+f.schema+".wx_query_snapshot",Integer.class));long id=f.farm();var loc=f.db.tx(()->repo.currentLocation(id,true));var e=assertThrows(WeatherFailure.class,()->f.db.tx(()->snapshots.create("USER:9998",loc,"HISTORY","a".repeat(64),f.db.now(),new WeatherQueryRepository.Query("SELECT NULL::uuid value_id,NULL::uuid capture_id,NULL::timestamptz interval_end,NULL::text variable WHERE false",List.of()))));assertEquals(429,e.status());assertEquals(100,f.db.jdbc.queryForObject("SELECT count(*) FROM "+f.schema+".wx_query_snapshot",Integer.class));pass("snapshot-cluster100-physical-bound");
  }
 }
 static void resultBounds()throws Exception{
  try(var f=new WeatherTestDatabase()){
   var repo=new WeatherAcquisitionRepository(f.db);long id=f.farm();var loc=f.db.tx(()->repo.currentLocation(id,true));var snapshots=new WeatherQuerySnapshots(f.db,new WeatherQueryRepository(f.db),cursor());
   var e=assertThrows(WeatherFailure.class,()->f.db.tx(()->snapshots.create("USER:101",loc,"HISTORY","a".repeat(64),f.db.now(),new WeatherQueryRepository.Query("SELECT gen_random_uuid() value_id,gen_random_uuid() capture_id,statement_timestamp() interval_end,'precipitation' variable FROM generate_series(1,3001)",List.of()))));assertEquals(400,e.status());assertEquals(0,f.db.jdbc.queryForObject("SELECT count(*) FROM "+f.schema+".wx_query_snapshot",Integer.class));pass("snapshot3001-rejects-entire-selection");
   assertThrows(org.springframework.dao.DataIntegrityViolationException.class,()->f.db.jdbc.update("INSERT INTO "+f.schema+".wx_query_snapshot VALUES(?,'USER:101',?,?,1,'HISTORY',repeat('a',64),repeat('b',64),statement_timestamp(),statement_timestamp(),statement_timestamp()+interval '24 hours',1,jsonb_build_array(jsonb_build_object('junk',repeat('x',524289))))",UUID.randomUUID(),id,loc.id()));pass("snapshot512KiB-database-bound");
  }
 }
 static void invalidCoordinates()throws Exception{
  try(var f=new WeatherTestDatabase()){
   var jobs=new WeatherJobRepository(f.db,new WeatherAcquisitionRepository(f.db));for(String value:new String[]{"NULL","'NaN'::float8","'Infinity'::float8","91"}){long id=f.farm();f.db.jdbc.execute("UPDATE "+f.schema+".farm SET latitude="+value+" WHERE id="+id);assertThrows(WeatherFailure.class,()->jobs.enroll(id,2,true));}assertEquals(0,f.db.jdbc.queryForObject("SELECT count(*) FROM "+f.schema+".wx_job",Integer.class));pass("invalid-coordinates-cannot-enroll-or-enqueue");
  }
 }
 static void closedFlight()throws Exception{
  try(var f=new WeatherTestDatabase()){
   var jobs=new WeatherJobRepository(f.db,new WeatherAcquisitionRepository(f.db));var loc=jobs.enroll(f.farm(),1,true);var w=new Window(Instant.parse("2026-11-01T00:00:00Z"),Instant.parse("2026-11-02T00:00:00Z"));jobs.enqueue(loc,Dataset.OPEN_METEO_ERA5_V1,"BACKFILL",w,"TEST:closed-flight",1L);var entered=new CountDownLatch(1);var release=new CountDownLatch(1);var http=new WeatherHttpClient(Clock.systemUTC()){@Override public Response fetch(Dataset d,Location l,Window logical){entered.countDown();try{assertTrue(release.await(5,TimeUnit.SECONDS));return new Response(java.nio.file.Files.readAllBytes(java.nio.file.Path.of("docs/weather-001/c0-v2/fixtures/era5-one-day.json")),Instant.now().minusSeconds(1),Instant.now());}catch(Exception e){throw new IllegalStateException(e);}}};var worker=new WeatherWorker(new WeatherSettings(true,false,true,false),jobs,http,Clock.systemUTC());var pool=Executors.newSingleThreadExecutor();try{var result=pool.submit(worker::processOne);assertTrue(entered.await(3,TimeUnit.SECONDS));worker.close();release.countDown();assertTrue(result.get(5,TimeUnit.SECONDS));assertEquals(0,f.db.jdbc.queryForObject("SELECT count(*) FROM "+f.schema+".wx_capture",Integer.class));assertEquals(1,f.db.jdbc.queryForObject("SELECT count(*) FROM "+f.schema+".wx_attempt WHERE outcome='RESERVED'",Integer.class));pass("shutdown-during-http-discards-result-retains-reservation");}finally{release.countDown();worker.close();pool.shutdownNow();}
  }
 }
}
