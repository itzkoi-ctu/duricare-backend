package ctu.project.DuriCare.device.weather;

import ctu.project.DuriCare.testing.IsolatedDatabaseTest;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.AbstractDataSource;
import java.sql.*;
import java.lang.reflect.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.jupiter.api.Assertions.*;
import static ctu.project.DuriCare.device.weather.WeatherTypes.*;

@IsolatedDatabaseTest
class WeatherSnapshotConcurrencyIntegrationTest {
    WeatherQueryIntegrationTest setup()throws Exception{var t=new WeatherQueryIntegrationTest();t.setup();return t;}
    @Test void ownerPagesSucceedDuringIdleQueuePrecheck()throws Exception{
        var t=setup();var f=t.f;var w=t.past(2);t.persist(t.batch(Kind.HISTORICAL_FORECAST,w,BigDecimal.ONE,f.db.now().minusSeconds(1)));
        var start=Instant.now().truncatedTo(java.time.temporal.ChronoUnit.HOURS).plusSeconds(3600);var future=new Window(start,start.plusSeconds(48*3600));
        t.persist(t.batch(Kind.FORECAST,future,BigDecimal.ONE,f.db.now().minusSeconds(1)));
        var ready=new CountDownLatch(1);var once=new AtomicBoolean();
        var source=new AbstractDataSource(){
            public Connection getConnection()throws SQLException{return wrap(f.runtime.getConnection());}
            public Connection getConnection(String u,String p)throws SQLException{return wrap(f.runtime.getConnection(u,p));}
            Connection wrap(Connection c){return (Connection)Proxy.newProxyInstance(Connection.class.getClassLoader(),new Class<?>[]{Connection.class},(proxy,m,args)->{
                try{Object value=m.invoke(c,args);
                    if(m.getName().equals("prepareStatement") && (args[0].toString().contains("wx_attempt") || args[0].toString().contains("SELECT EXISTS(SELECT 1 FROM")) && value instanceof PreparedStatement){
                        var st=(PreparedStatement)value;
                        return Proxy.newProxyInstance(PreparedStatement.class.getClassLoader(),new Class<?>[]{PreparedStatement.class},(pr,method,a)->{
                            try{if(method.getName().equals("executeQuery")&&once.compareAndSet(false,true)){ready.countDown();Thread.sleep(1500);}return method.invoke(st,a);}
                            catch(InvocationTargetException e){throw e.getCause();}
                        });
                    }return value;
                }catch(InvocationTargetException e){throw e.getCause();}
            });}
        };
        var db=new WeatherDatabase(source,f.schema);var jobs=new WeatherJobRepository(db,new WeatherAcquisitionRepository(db));var pool=Executors.newSingleThreadExecutor();
        try{
            var claim=pool.submit(()->jobs.claim(true,false));assertTrue(ready.await(10,TimeUnit.SECONDS));
            try(var owner=t.owner()){
                var history=t.service.history(t.location.farmId(),Kind.HISTORICAL_FORECAST,w.from(),w.to(),null,null,1,null,null);
                assertEquals(1,history.items().size());assertNotNull(history.page().nextCursor());
                var forecast=t.service.forecasts(t.location.farmId(),future.from(),future.to(),null,null,null,null,1,true,null);
                assertEquals(1,forecast.items().size());assertEquals(192,forecast.items().get(0).values().size());
            }
            assertFalse(claim.isDone(),"Owner pages must finish while idle claimant still holds acquisition control");
            assertNull(claim.get(10,TimeUnit.SECONDS));
        }finally{pool.shutdownNow();f.close();}
    }
    @Test void simultaneousReadersCannotExceedActorQuota()throws Exception{
        var t=setup();var w=t.past(2);
        try(var owner=t.owner()){for(int i=0;i<4;i++)t.service.history(t.location.farmId(),Kind.HISTORICAL_FORECAST,w.from(),w.to(),null,null,1,null,null);}
        var pool=Executors.newFixedThreadPool(2);var go=new CountDownLatch(1);
        Callable<Integer> create=()->{go.await();try(var owner=t.owner()){
            try{t.service.history(t.location.farmId(),Kind.HISTORICAL_FORECAST,w.from(),w.to(),null,null,1,null,null);return 200;}
            catch(WeatherFailure e){return e.status();}
        }};
        try{var a=pool.submit(create);var b=pool.submit(create);go.countDown();var result=new java.util.HashSet<>(java.util.List.of(a.get(10,TimeUnit.SECONDS),b.get(10,TimeUnit.SECONDS)));assertEquals(java.util.Set.of(200,429),result);
            assertEquals(5,t.f.db.jdbc.queryForObject("SELECT count(*) FROM "+t.f.schema+".wx_query_snapshot",Integer.class));
        }finally{pool.shutdownNow();t.f.close();}
    }
    @Test void quotaLockIsReleasedOnRollback()throws Exception{
        var t=setup();var w=t.past(2);
        try(var owner=t.owner()){
            t.f.admin("ALTER TABLE @.wx_query_snapshot ADD CONSTRAINT test_reject CHECK(false)");
            assertThrows(WeatherFailure.class,()->t.service.history(t.location.farmId(),Kind.HISTORICAL_FORECAST,w.from(),w.to(),null,null,1,null,null));
            assertEquals(0,t.f.db.jdbc.queryForObject("SELECT count(*) FROM "+t.f.schema+".wx_query_snapshot",Integer.class));
            try(var c=t.f.runtime.getConnection();var st=c.prepareStatement("SELECT id FROM "+t.f.schema+".wx_worker_slot WHERE id=0 FOR UPDATE NOWAIT")){
                c.setAutoCommit(false);try(var rs=st.executeQuery()){assertTrue(rs.next());assertEquals(0,rs.getInt(1));}c.rollback();
            }
            t.f.admin("ALTER TABLE @.wx_query_snapshot DROP CONSTRAINT test_reject");
            assertDoesNotThrow(()->t.service.history(t.location.farmId(),Kind.HISTORICAL_FORECAST,w.from(),w.to(),null,null,1,null,null));
        }finally{t.f.close();}
    }
    @Test void existingInlineCleanupReclaimsExpiredQuota()throws Exception{
        var t=setup();var w=t.past(2);
        try(var owner=t.owner()){
            for(int i=0;i<5;i++)t.service.history(t.location.farmId(),Kind.HISTORICAL_FORECAST,w.from(),w.to(),null,null,1,null,null);
            t.f.admin("UPDATE @.wx_query_snapshot SET created_at=created_at-interval '2 days',expires_at=expires_at-interval '2 days'");
            assertDoesNotThrow(()->t.service.history(t.location.farmId(),Kind.HISTORICAL_FORECAST,w.from(),w.to(),null,null,1,null,null));
            assertEquals(1,t.f.db.jdbc.queryForObject("SELECT count(*) FROM "+t.f.schema+".wx_query_snapshot",Integer.class));
        }finally{t.f.close();}
    }

    @Test void enqueueAfterEmptyHintIsPickedUpByNextClaimWithoutBudgetLoss()throws Exception{
        var t=setup();var ready=new CountDownLatch(1);var release=new CountDownLatch(1);var once=new AtomicBoolean();
        var source=new AbstractDataSource(){
            public Connection getConnection()throws SQLException{return wrap(t.f.runtime.getConnection());}
            public Connection getConnection(String u,String p)throws SQLException{return wrap(t.f.runtime.getConnection(u,p));}
            Connection wrap(Connection c){return (Connection)Proxy.newProxyInstance(Connection.class.getClassLoader(),new Class<?>[]{Connection.class},(proxy,m,args)->{
                try{Object value=m.invoke(c,args);
                    if(m.getName().equals("prepareStatement") && args[0].toString().contains("SELECT EXISTS(SELECT 1 FROM") && value instanceof PreparedStatement){var st=(PreparedStatement)value;
                        return Proxy.newProxyInstance(PreparedStatement.class.getClassLoader(),new Class<?>[]{PreparedStatement.class},(pr,method,a)->{
                            try{Object result=method.invoke(st,a);if(method.getName().equals("executeQuery")&&once.compareAndSet(false,true)){ready.countDown();if(!release.await(10,TimeUnit.SECONDS))throw new AssertionError("Hint not released");}return result;}
                            catch(InvocationTargetException e){throw e.getCause();}
                        });
                    }return value;
                }catch(InvocationTargetException e){throw e.getCause();}
            });}
        };
        var db=new WeatherDatabase(source,t.f.schema);var idle=new WeatherJobRepository(db,new WeatherAcquisitionRepository(db));var pool=Executors.newSingleThreadExecutor();
        try{
            var first=pool.submit(()->idle.claim(true,false));assertTrue(ready.await(10,TimeUnit.SECONDS));
            var job=t.jobs.enqueue(t.location,Dataset.OPEN_METEO_FORECAST_V1,"POLL",t.past(2),"TEST:hint:"+java.util.UUID.randomUUID(),101L);
            release.countDown();assertNull(first.get(10,TimeUnit.SECONDS));
            assertEquals(0,t.f.db.jdbc.queryForObject("SELECT count(*) FROM "+t.f.schema+".wx_attempt",Integer.class));
            var claimed=t.jobs.claim(true,false);assertNotNull(claimed);assertEquals(job,claimed.jobId());
            assertEquals(1,t.f.db.jdbc.queryForObject("SELECT count(*) FROM "+t.f.schema+".wx_attempt",Integer.class));
        }finally{release.countDown();pool.shutdownNow();t.f.close();}
    }

}
