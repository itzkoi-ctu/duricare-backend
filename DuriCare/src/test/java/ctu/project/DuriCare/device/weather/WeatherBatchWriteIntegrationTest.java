package ctu.project.DuriCare.device.weather;

import ctu.project.DuriCare.testing.IsolatedDatabaseTest;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.AbstractDataSource;
import javax.sql.DataSource;
import java.lang.reflect.*;
import java.sql.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;
import static ctu.project.DuriCare.device.weather.WeatherTypes.*;

@IsolatedDatabaseTest
class WeatherBatchWriteIntegrationTest {
    static Object wrap(Object target,Class<?> type,AtomicInteger calls,long delay){
        return Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{type},(proxy,method,args)->{
            try{
                if(method.getName().startsWith("execute")){calls.incrementAndGet();Thread.sleep(delay);}
                Object value=method.invoke(target,args);
                if(value instanceof PreparedStatement)return wrap(value,PreparedStatement.class,calls,delay);
                if(value instanceof Statement)return wrap(value,Statement.class,calls,delay);
                return value;
            }catch(InvocationTargetException e){throw e.getCause();}
        });
    }
    static DataSource delayed(DataSource source,AtomicInteger calls,long delay){return new AbstractDataSource(){
        @Override public Connection getConnection()throws SQLException{return (Connection)wrap(source.getConnection(),Connection.class,calls,delay);}
        @Override public Connection getConnection(String u,String p)throws SQLException{return (Connection)wrap(source.getConnection(u,p),Connection.class,calls,delay);}
    };}
    @Test void fullWeekAtTwentyMillisecondStatementLatencyCommitsWithinUnchangedBudgetAndDeduplicates()throws Exception{
        try(var f=new WeatherTestDatabase()){
            var fast=new WeatherJobRepository(f.db,new WeatherAcquisitionRepository(f.db));var loc=fast.enroll(f.farm(),1,true);
            var from=Instant.parse("2026-11-01T00:00:00Z");var window=new Window(from,from.plusSeconds(7*86400));
            var id=fast.enqueue(loc,Dataset.OPEN_METEO_ERA5_V1,"BACKFILL",window,"TEST:slow:"+UUID.randomUUID(),1L);var lease=fast.claim(false,true);
            var points=new ArrayList<Point>();for(int h=0;h<168;h++)for(var v:Variable.values()){
                var t=from.plusSeconds(h*3600L);points.add(new Point(v,t,v==Variable.precipitation?t.plusSeconds(3600):t,new java.math.BigDecimal(v==Variable.temperature_2m?"30.9":v==Variable.relative_humidity_2m?"74":v==Variable.weather_code?"95":"0.1")));
            }
            var now=Instant.now();var batch=new Batch(Kind.REANALYSIS,Dataset.OPEN_METEO_ERA5_V1,window,now,now,java.time.LocalDate.of(2026,11,1),java.time.LocalDate.of(2026,11,8),10d,105d,1d,"GMT",0,"a".repeat(64),"b".repeat(64),points,true);
            var calls=new AtomicInteger();var slowDb=new WeatherDatabase(delayed(f.runtime,calls,20),f.schema);var slow=new WeatherJobRepository(slowDb,new WeatherAcquisitionRepository(slowDb));
            long start=System.nanoTime();var captures=slow.complete(lease,List.of(batch),1000);long elapsed=(System.nanoTime()-start)/1000000;
            assertTrue(elapsed<15000,"elapsed="+elapsed);assertTrue(calls.get()<60,"statements="+calls.get());
            assertEquals(captures,fast.complete(lease,List.of(batch),1000));
            assertEquals("SUCCEEDED",f.db.jdbc.queryForObject("SELECT state FROM "+f.schema+".wx_job WHERE id=?",String.class,id));
            assertEquals(672,f.db.jdbc.queryForObject("SELECT count(*) FROM "+f.schema+".wx_value_revision",Integer.class));
            // A separate acquisition reuses all immutable values, preserving IDs.
            var second=fast.enqueue(loc,Dataset.OPEN_METEO_ERA5_V1,"BACKFILL",window,"TEST:again:"+UUID.randomUUID(),1L);var next=fast.claim(false,true);fast.complete(next,List.of(batch),1000);
            assertEquals(672,f.db.jdbc.queryForObject("SELECT count(*) FROM "+f.schema+".wx_value_revision",Integer.class));
            assertEquals(1344,f.db.jdbc.queryForObject("SELECT count(*) FROM "+f.schema+".wx_capture_value",Integer.class));
            System.out.println("BATCH_LATENCY_TEST elapsedMs="+elapsed+" statements="+calls.get()+" points=672 injectedDelayMs=20");
        }
    }
    @Test void membershipConstraintFailureRollsBackEveryBatchAndCheckpoint()throws Exception{
        try(var f=new WeatherTestDatabase()){
            var jobs=new WeatherJobRepository(f.db,new WeatherAcquisitionRepository(f.db));var loc=jobs.enroll(f.farm(),1,true);var from=Instant.parse("2026-11-01T00:00:00Z");var w=new Window(from,from.plusSeconds(7*86400));
            var id=jobs.enqueue(loc,Dataset.OPEN_METEO_ERA5_V1,"BACKFILL",w,"TEST:rollback:"+UUID.randomUUID(),1L);var lease=jobs.claim(false,true);var points=new ArrayList<Point>();
            for(int i=0;i<251;i++)points.add(new Point(i%2==0?Variable.temperature_2m:Variable.relative_humidity_2m,from.plusSeconds((i/2)*3600L),from.plusSeconds((i/2)*3600L),java.math.BigDecimal.ONE));points.add(points.get(0));
            var now=Instant.now();var b=new Batch(Kind.REANALYSIS,Dataset.OPEN_METEO_ERA5_V1,w,now,now,LocalDate.of(2026,11,1),LocalDate.of(2026,11,8),10d,105d,1d,"GMT",0,"a".repeat(64),"b".repeat(64),points,true);
            var error=assertThrows(org.springframework.dao.DataIntegrityViolationException.class,()->jobs.complete(lease,List.of(b),1000));
            assertTrue(error.getMessage().contains("duplicate key"),error.getClass().getSimpleName());
            for(String table:List.of("wx_capture","wx_value_revision","wx_capture_value"))assertEquals(0,f.db.jdbc.queryForObject("SELECT count(*) FROM "+f.schema+"."+table,Integer.class));
            assertEquals(0,f.db.jdbc.queryForObject("SELECT next_chunk FROM "+f.schema+".wx_job WHERE id=?",Integer.class,id));
        }
    }
}
