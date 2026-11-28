package ctu.project.DuriCare.device.source;

import ctu.project.DuriCare.device.iotlab.sample.*;
import com.zaxxer.hikari.*;
import java.util.*;
import java.time.*;
import org.junit.jupiter.api.*;
import static org.assertj.core.api.Assertions.*;

/** Runs the inherited production parser/HTTP/recovery suite with an independent LOGIN pool. */
class RuntimeRoleIntegrationTest extends SampleIntegrationTest {
 SampleResources isolated;HikariDataSource samplePool;String role;
 @Override @BeforeAll void start()throws Exception{
  super.start();
  // The base creates only a synthetic sample schema for its old fixture role; preserve it as test evidence,
  // then use a fresh schema instance here bound to the independently authenticated runtime.
  f.root.execute("ALTER SCHEMA duricare_iotlab_sample RENAME TO test_old_sample_"+f.suffix);
  role="test_rr_"+f.suffix;
  f.root.execute(f.resource("iotlab-sample-role-expand.sql").replace("__APP_SCHEMA__",f.app).replace("__SAMPLE_ROLE__",role));
  String password=UUID.randomUUID().toString();f.root.execute("ALTER ROLE "+role+" LOGIN PASSWORD '"+password+"'");
  f.root.execute(f.resource("iotlab-sample-expand.sql").replace("__APP_SCHEMA__",f.app).replace("__RUNTIME_ROLE__",role).replace("duricare_source_ops",f.privateSchema));
  var config=new HikariConfig();config.setJdbcUrl(System.getenv("IOTLAB_TEST_DB_URL"));config.setUsername(role);config.setPassword(password);config.setMaximumPoolSize(2);config.setMinimumIdle(0);config.setConnectionTimeout(1500);config.setSchema(f.app);config.setPoolName("TEST-independent-sample");samplePool=new ZoneSourceProtocolSupport.TracingPool(config,s.trace);
  String database=f.root.queryForObject("SELECT current_database()",String.class);
  isolated=RuntimeRoleTestSupport.resources(samplePool,f.app,database,role,f.privateSchema,f.factory.getObject());
  store=new SampleStore(isolated,f.users,new SampleSettings(true,true),new SourceIdentityProperties(true,false),properties,new ZoneSourceSettings(true),catalog);
  // Any invocation of the primary writer is a test failure. All samples must use the isolated writer core.
  var primary=org.mockito.Mockito.mock(IdempotentReadingWriter.class);org.mockito.Mockito.when(primary.writeSample(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any())).thenThrow(new AssertionError("PRIMARY_SAMPLE_WRITE_FORBIDDEN"));
  service=new SampleService(store,SampleTestSupport.transport(properties),primary,gate);
 }
 @Override @AfterAll void stop(){if(isolated!=null)isolated.destroy();super.stop();}
 @Test void independentAuthenticatedRoleHasNoOwnerMembershipAndPrimaryCatalogUnchanged(){
  assertThat(RuntimeRoleTestSupport.identity(isolated)).containsEntry("role",role);
  try(var actor=f.admin()){f.db.transaction(true,()->{f.catalog.requireReady();return null;});}
  assertThat(f.root.queryForObject("SELECT pg_has_role(?,'postgres','MEMBER')",Boolean.class,role)).isFalse();
  assertThat(f.db.jdbc.queryForObject("SELECT current_user",String.class)).isEqualTo(f.role);
 }
 @Test void sampleRoleCannotUpdateMappingOrReadLegacyReceipts(){
  var jdbc=new org.springframework.jdbc.core.JdbcTemplate(samplePool);
  assertThatThrownBy(()->jdbc.execute("UPDATE "+f.app+".iotlab_stream_mapping SET enabled=true")).isInstanceOf(org.springframework.dao.DataAccessException.class);
  assertThatThrownBy(()->jdbc.execute("SELECT * FROM "+f.privateSchema+".operation")).isInstanceOf(org.springframework.dao.DataAccessException.class);
  assertThatThrownBy(()->jdbc.execute("UPDATE "+f.app+".sensor_reading SET value=0")).isInstanceOf(org.springframework.dao.DataAccessException.class);
 }

 @Override SampleService configured(SampleSettings flags,SourceIdentityProperties identity,ctu.project.DuriCare.device.iotlab.IotLabProperties properties){
  var st=new SampleStore(isolated,f.users,flags,identity,properties,new ZoneSourceSettings(true),catalog);
  return new SampleService(st,SampleTestSupport.transport(properties),org.mockito.Mockito.mock(IdempotentReadingWriter.class),gate);
 }
 @Override @Test void routeChangeBetweenRowsYieldsTruthfulPartial()throws Exception{
  String id="TEST-isolated-partial-"+UUID.randomUUID();providerBody="{\"count\":2,\"value\":["+observation(id,"27 C")+","+observation("TEST-isolated-next-"+UUID.randomUUID(),"28 C")+"]}";
  var checks=new java.util.concurrent.atomic.AtomicInteger();beforeReply=()->s.trace.holdAfter=q->q.startsWith("select id from "+f.app+".app_user")&&checks.incrementAndGet()==4;
  var executor=java.util.concurrent.Executors.newSingleThreadExecutor();var request=executor.submit(this::execute);
  try{assertThat(s.trace.reached.await(4,java.util.concurrent.TimeUnit.SECONDS)).isTrue();f.root.update("UPDATE "+f.app+".source_stream SET retired_at=clock_timestamp() WHERE id=?",route.stream());s.trace.release.countDown();assertThat(request.get(5,java.util.concurrent.TimeUnit.SECONDS).body()).containsEntry("outcome","PARTIAL");}finally{s.trace.reset();executor.shutdownNow();}
  assertThat((List<?>)read().get("items")).hasSize(1);
 }

 @Override @org.junit.jupiter.params.ParameterizedTest @org.junit.jupiter.params.provider.ValueSource(strings={"mapping","assignment","claim","actor","run","transaction"})
 void edgeEvenTestOnlyReflectivePermitForgeryIsFenced(String kind)throws Exception{
  try(var actor=f.admin()){Object a=SampleTestSupport.admit(store,command);SampleTestSupport.start(store,a);SampleTestSupport.reserve(store,a);SampleTestSupport.reserve(store,a);SampleTestSupport.page(store,a,1);Object permit=SampleTestSupport.permit(store,a,kind);assertThatThrownBy(()->RuntimeRoleTestSupport.forged(store,isolated,a,permit,kind)).isInstanceOf(RuntimeException.class);}
  assertThat(f.root.queryForObject("SELECT count(*) FROM "+f.app+".sensor_reading WHERE source_stream_id=?",Long.class,route.stream())).isZero();assertThat((List<?>)read().get("items")).isEmpty();
 }
 @Test void allBusinessSqlAndCommitUseOnlySampleBackendPids()throws Exception{
  Set<Integer> pids=new HashSet<>();try(var one=samplePool.getConnection();var two=samplePool.getConnection()){pids.add(one.unwrap(org.postgresql.PGConnection.class).getBackendPID());pids.add(two.unwrap(org.postgresql.PGConnection.class).getBackendPID());}
  page("TEST-ISOLATED-SQL-"+UUID.randomUUID(),"27 C");s.trace.begin();try{assertThat(execute().body()).containsEntry("outcome","COMPLETED_SAMPLE");assertThat(s.trace.events).isNotEmpty();for(var event:s.trace.events)assertThat(pids).as("all recorded SQL/commits use limited physical connections").contains(((Number)event.get("pid")).intValue());}finally{s.trace.reset();}
 }
 @Test void changedSourcePolicyFailsProofButPrimaryCatalogStaysValid(){
  f.root.execute("ALTER POLICY rr_sample_read ON "+f.app+".source_stream USING(false)");
  try{assertThatThrownBy(this::execute).isInstanceOf(SampleFailure.class).extracting("code").isEqualTo("ITS_SCHEMA_NOT_READY");try(var actor=f.admin()){f.db.transaction(true,()->{f.catalog.requireReady();return null;});}}finally{f.root.execute("ALTER POLICY rr_sample_read ON "+f.app+".source_stream USING(true)");}
  assertThat(authCalls).hasValue(0);
 }
 @Test void extraBusinessColumnGrantDeniedBeforeHttp(){
  f.root.execute("GRANT UPDATE(enabled) ON "+f.app+".iotlab_stream_mapping TO "+role);
  try{assertThatThrownBy(this::execute).isInstanceOf(SampleFailure.class).extracting("code").isEqualTo("ITS_SCHEMA_NOT_READY");}finally{f.root.execute("REVOKE UPDATE(enabled) ON "+f.app+".iotlab_stream_mapping FROM "+role);}assertThat(authCalls).hasValue(0);
 }
 @Test void independentPoolClosesAtOwnedShutdown(){var config=new HikariConfig();config.setJdbcUrl(System.getenv("IOTLAB_TEST_DB_URL"));config.setUsername(role);config.setPassword("TEST-wrong");config.setMinimumIdle(0);config.setInitializationFailTimeout(-1);var pool=new HikariDataSource(config);pool.close();assertThat(pool.isClosed()).isTrue();}

 @Test void unrelatedTableGrantRefusedBySampleReadiness(){f.root.execute("GRANT SELECT ON "+f.app+".farm TO "+role);try{assertThatThrownBy(this::execute).isInstanceOf(SampleFailure.class).extracting("code").isEqualTo("ITS_SCHEMA_NOT_READY");}finally{f.root.execute("REVOKE SELECT ON "+f.app+".farm FROM "+role);}assertThat(authCalls).hasValue(0);}

 @org.junit.jupiter.params.ParameterizedTest @org.junit.jupiter.params.provider.ValueSource(strings={"foreign-writer","primary-transaction"})
 void validPermitCannotCrossTransactionResources(String variant)throws Exception{
  try(var actor=f.admin()){
   Object admitted=SampleTestSupport.admit(store,command);SampleTestSupport.start(store,admitted);SampleTestSupport.reserve(store,admitted);SampleTestSupport.reserve(store,admitted);SampleTestSupport.page(store,admitted,1);Object permit=SampleTestSupport.permit(store,admitted,"");
   if(variant.equals("foreign-writer")){
    var primary=new IdempotentReadingWriter(f.db.jdbc,new SourceSchemaCheck(f.db.jdbc,f.factory.getObject()),new SourceIdentityProperties(true,false));
    assertThatThrownBy(()->SampleTestSupport.writeWithPermit(store,primary,admitted,permit,"",true)).isInstanceOf(SampleFailure.class).extracting("code").isEqualTo("ITS_STORE_UNAVAILABLE");
   }else assertThatThrownBy(()->f.db.transaction(false,()->{RuntimeRoleTestSupport.forged(store,isolated,admitted,permit,"transaction");return null;})).isInstanceOf(SampleFailure.class).extracting("code").isEqualTo("ITS_STORE_UNAVAILABLE");
  }
  assertThat((List<?>)read().get("items")).isEmpty();assertThat(authCalls).hasValue(0);
 }
 @Test void samplePoolOutageCannotFallBackToHealthyPrimary(){
  var config=new HikariConfig();config.setJdbcUrl(samplePool.getJdbcUrl());config.setUsername(role);config.setPassword(samplePool.getPassword());config.setMinimumIdle(0);config.setMaximumPoolSize(1);config.setConnectionTimeout(1000);config.setSchema(f.app);
  var failedPool=new HikariDataSource(config);var failed=RuntimeRoleTestSupport.resources(failedPool,f.app,f.root.queryForObject("SELECT current_database()",String.class),role,f.privateSchema,f.factory.getObject());
  var failedStore=new SampleStore(failed,f.users,new SampleSettings(true,true),new SourceIdentityProperties(true,false),properties,new ZoneSourceSettings(true),catalog);failed.destroy();
  var primary=org.mockito.Mockito.mock(IdempotentReadingWriter.class);var svc=new SampleService(failedStore,SampleTestSupport.transport(properties),primary,gate);
  try(var actor=f.admin()){assertThatThrownBy(()->svc.execute(command)).isInstanceOf(SampleFailure.class).extracting("code").isEqualTo("ITS_STORE_UNAVAILABLE");}
  assertThat(f.db.jdbc.queryForObject("SELECT 1",Integer.class)).isEqualTo(1);org.mockito.Mockito.verifyNoInteractions(primary);assertThat(authCalls).hasValue(0);assertThat(dataCalls).hasValue(0);
 }
 @Test void actualCatalogCanBeWrappedAndLoadedWithExactByteHash()throws Exception{
  RuntimeRoleTestSupport.exportAndVerify(isolated,f.role,f.privateSchema,java.nio.file.Path.of("target/runtime-role-evidence"));
 }
}
