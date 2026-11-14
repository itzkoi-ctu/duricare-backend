package ctu.project.DuriCare.device.weather;
import java.util.*;
import java.time.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.jupiter.api.Assertions.*;
import static ctu.project.DuriCare.device.weather.WeatherTypes.*;

public class WeatherFailureProbe {
 public static void main(String[] a)throws Exception{checkpointFailure();heartbeatConnectionLoss();}
 static Window day(){return new Window(Instant.parse("2026-11-01T00:00:00Z"),Instant.parse("2026-11-02T00:00:00Z"));}
 static byte[] body()throws Exception{return java.nio.file.Files.readAllBytes(java.nio.file.Path.of("docs/weather-001/c0-v2/fixtures/era5-one-day.json"));}
 static void checkpointFailure()throws Exception{
  try(var f=new WeatherTestDatabase()){
   var jobs=new WeatherJobRepository(f.db,new WeatherAcquisitionRepository(f.db));var loc=jobs.enroll(f.farm(),1,true);jobs.enqueue(loc,Dataset.OPEN_METEO_ERA5_V1,"BACKFILL",day(),"TEST:checkpoint-failure",1L);var lease=jobs.claim(false,true);
   f.admin("CREATE FUNCTION @.test_fail_checkpoint() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.next_chunk>OLD.next_chunk THEN RAISE EXCEPTION 'TEST injected checkpoint failure'; END IF; RETURN NEW; END $$;CREATE TRIGGER test_fail_checkpoint BEFORE UPDATE ON @.wx_job FOR EACH ROW EXECUTE FUNCTION @.test_fail_checkpoint()");
   var batches=new WeatherAdapter().parse(body(),Dataset.OPEN_METEO_ERA5_V1,loc,day(),Instant.now().minusSeconds(1),Instant.now());assertThrows(org.springframework.dao.DataAccessException.class,()->jobs.complete(lease,batches,100));
   for(String table:List.of("wx_capture","wx_value_revision","wx_capture_value"))assertEquals(0,f.db.jdbc.queryForObject("SELECT count(*) FROM "+f.schema+"."+table,Integer.class));assertEquals(0,f.db.jdbc.queryForObject("SELECT next_chunk FROM "+f.schema+".wx_job",Integer.class));assertEquals("RESERVED",f.db.jdbc.queryForObject("SELECT outcome FROM "+f.schema+".wx_attempt",String.class));System.out.println("PROBE_PASS checkpoint-failure-rolls-back-data-and-checkpoint-retains-reservation");
  }
 }
 static void heartbeatConnectionLoss()throws Exception{
  try(var f=new WeatherTestDatabase()){
   var fail=new AtomicBoolean();var source=new org.springframework.jdbc.datasource.AbstractDataSource(){@Override public java.sql.Connection getConnection()throws java.sql.SQLException{if(fail.get())throw new java.sql.SQLException("TEST disconnected heartbeat datasource");return f.runtime.getConnection();}@Override public java.sql.Connection getConnection(String u,String p)throws java.sql.SQLException{return getConnection();}};
   var db=new WeatherDatabase(source,f.schema);var jobs=new WeatherJobRepository(db,new WeatherAcquisitionRepository(db));var loc=jobs.enroll(f.farm(),1,true);jobs.enqueue(loc,Dataset.OPEN_METEO_ERA5_V1,"BACKFILL",day(),"TEST:heartbeat-loss",1L);var entered=new CountDownLatch(1);var release=new CountDownLatch(1);byte[] bytes=body();var http=new WeatherHttpClient(Clock.systemUTC()){@Override public Response fetch(Dataset d,Location l,Window w){entered.countDown();try{assertTrue(release.await(5,TimeUnit.SECONDS));}catch(InterruptedException e){throw new IllegalStateException(e);}return new Response(bytes,Instant.now().minusSeconds(1),Instant.now());}};
   var executor=Executors.newSingleThreadExecutor();try(var worker=new WeatherWorker(new WeatherSettings(true,false,true,false),jobs,http,Clock.systemUTC())){var result=executor.submit(worker::processOne);assertTrue(entered.await(3,TimeUnit.SECONDS));fail.set(true);worker.heartbeat();fail.set(false);release.countDown();assertTrue(result.get(5,TimeUnit.SECONDS));assertEquals(0,f.db.jdbc.queryForObject("SELECT count(*) FROM "+f.schema+".wx_capture",Integer.class));assertEquals(0,f.db.jdbc.queryForObject("SELECT next_chunk FROM "+f.schema+".wx_job",Integer.class));assertEquals("RESERVED",f.db.jdbc.queryForObject("SELECT outcome FROM "+f.schema+".wx_attempt",String.class));System.out.println("PROBE_PASS lost-heartbeat-connection-discards-result-without-checkpoint");}finally{release.countDown();executor.shutdownNow();}
  }
 }
}
