import java.sql.*; import java.nio.file.*; import java.util.*; import tools.jackson.databind.json.JsonMapper;
class IotLabPhase1BReadOnlyProbe {
 public static void main(String[] args) throws Exception {
  try(var db=DriverManager.getConnection(System.getenv("DB_URL"),System.getenv("DB_USERNAME"),System.getenv("DB_PASSWORD"))) {
   db.setReadOnly(true); var output=new LinkedHashMap<String,Object>(); var queries=new LinkedHashMap<String,String>();
   queries.put("latestReadings","select distinct on (r.sensor_id) r.id,r.sensor_id,s.zone_id,s.type,r.value,r.record_at,r.source from public.sensor_reading r join public.sensor s on s.id=r.sensor_id where s.zone_id in (select zone_id from public.iotlab_stream_mapping where enabled=true) order by r.sensor_id,r.record_at desc,r.id desc");
   queries.put("alerts","select a.id,a.zone_id,a.type,a.source,a.created_at,a.resolved,a.message from public.alert a where a.zone_id in (select zone_id from public.iotlab_stream_mapping where enabled=true) order by a.id");
   queries.put("cadence","with gaps as (select m.stream_id,m.station_id,extract(epoch from (r.record_at-lag(r.record_at) over (partition by r.sensor_id order by r.record_at))) as seconds from public.sensor_reading r join public.sensor s on s.id=r.sensor_id join public.iotlab_stream_mapping m on m.zone_id=s.zone_id and m.sensor_type=s.type where r.source='IOTLAB' and r.record_at>=now()-interval '3 days') select stream_id,station_id,count(*) as gaps,percentile_cont(0.5) within group (order by seconds) as median_seconds,min(seconds) as min_seconds,max(seconds) as max_seconds from gaps where seconds>0 group by stream_id,station_id order by stream_id");
   queries.put("devTestSchemas","select count(*) as count from pg_namespace where nspname like 'test_iotlab_%'");
   for(var q:queries.entrySet()) { var rows=new ArrayList<Map<String,Object>>(); try(var rs=db.createStatement().executeQuery(q.getValue())) { while(rs.next()) { var row=new LinkedHashMap<String,Object>(); for(int i=1;i<=rs.getMetaData().getColumnCount();i++) row.put(rs.getMetaData().getColumnLabel(i),rs.getString(i)); rows.add(row); } } output.put(q.getKey(),rows); }
   Files.writeString(Path.of("verification/iotlab-phase1b-lite/database-independent-evidence.json"),JsonMapper.builder().build().writerWithDefaultPrettyPrinter().writeValueAsString(output)); System.out.println("Read-only evidence saved");
  } catch(Exception e) {System.err.println("Read-only verification failed: "+e.getClass().getSimpleName());System.exit(1);}
 }
}
