import java.sql.*; import java.nio.file.*; import java.util.*; import tools.jackson.databind.json.JsonMapper;
class IotLabOperationalDbProbe {
 public static void main(String[] args) throws Exception {
  try(var db=DriverManager.getConnection(System.getenv("DB_URL"),System.getenv("DB_USERNAME"),System.getenv("DB_PASSWORD"))) {
   db.setReadOnly(true); var result=new LinkedHashMap<String,Object>();
   var queries=new LinkedHashMap<String,String>();
   queries.put("recentRuns", "select id,started_at,completed_at,trigger,outcome from public.iotlab_run_log order by started_at desc,id desc limit 20");
   queries.put("mappingHealth", "select m.id,m.stream_id,m.last_result_time,h.notified,h.notified_state,h.transitioned_at from public.iotlab_stream_mapping m left join public.iotlab_health_notification_state h on h.mapping_id=m.id order by m.stream_id");
   queries.put("privacy", "select relname,relrowsecurity,has_table_privilege('anon',oid,'SELECT') as anon_select,has_table_privilege('authenticated',oid,'SELECT') as authenticated_select from pg_class where oid in ('public.iotlab_run_log'::regclass,'public.iotlab_health_notification_state'::regclass)");
   queries.put("devTestFixtures", "select (select count(*) from pg_namespace where nspname like 'test_iotlab_%') as test_schemas,(select count(*) from public.zone where code like 'TEST-IOTLAB-%' or code='TEST-PRE-IOTLAB-LEGACY') as test_zones");
   for(var q:queries.entrySet()) { var rows=new ArrayList<Map<String,Object>>(); try(var rs=db.createStatement().executeQuery(q.getValue())) { while(rs.next()) { var row=new LinkedHashMap<String,Object>(); for(int i=1;i<=rs.getMetaData().getColumnCount();i++) row.put(rs.getMetaData().getColumnLabel(i),rs.getString(i)); rows.add(row); } } result.put(q.getKey(),rows); }
   Files.writeString(Path.of("verification/iotlab-phase1a1-prime/database-operational-evidence.json"),JsonMapper.builder().build().writerWithDefaultPrettyPrinter().writeValueAsString(result));
   System.out.println("Read-only database evidence saved");
  } catch(Exception e) {System.err.println("Read-only probe failed: "+e.getClass().getSimpleName());System.exit(1);}
 }
}
