import java.sql.*;
import java.time.*;
import java.util.*;
import tools.jackson.databind.ObjectMapper;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/** Explicitly invoked verification utility, NEVER an application runner.
 * Uses only two exact TEST codes and one exact TEST user. No raw passwords/tokens in output.
 * Run with existing dependency classpath and DB_* env. cleanup is mandatory after verification. */
public class MoistureFixture {
 static final String FARM="TEST-MOISTURE-20261007", EMAIL="test-moisture-20261007@example.invalid";
 static final String DRY="TEST-DRY-20261007", SPARSE="TEST-SPARSE-20261007";
 public static void main(String[] args) throws Exception {
  try(var db=DriverManager.getConnection(System.getenv("DB_URL"),System.getenv("DB_USERNAME"),System.getenv("DB_PASSWORD"))) {
   var out=new LinkedHashMap<String,Object>(); db.setAutoCommit(false);
   if(args[0].equals("seed")) {
    try(var check=db.prepareStatement("select count(*) from farm where name=?")){check.setString(1,FARM);try(var rows=check.executeQuery()){rows.next();if(rows.getInt(1)!=0)throw new IllegalStateException("TEST farm already exists; inspect before proceeding");}}
    long farm;
    try(var q=db.prepareStatement("insert into farm(name,location,area,latitude,longitude) values(?,'Synthetic verification only',1,10.03,105.77) returning id")) {
     q.setString(1,FARM);try(var row=q.executeQuery()){row.next();farm=row.getLong(1);}
    }
    Instant now=Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
    for(String code:List.of(DRY,SPARSE)) {
     long zone,sensor;
     try(var q=db.prepareStatement("insert into zone(code,name,area,soil_type,farm_id) values(?,?,1,'TEST',?) returning id")) {
      q.setString(1,code);q.setString(2,code);q.setLong(3,farm);try(var row=q.executeQuery()){row.next();zone=row.getLong(1);}
     }
     try(var q=db.prepareStatement("insert into tree(variety,growth_stage,zone_id) values('TEST','PHAT_TRIEN_TRAI',?)")){q.setLong(1,zone);q.executeUpdate();}
     try(var q=db.prepareStatement("insert into sensor(type,unit,zone_id) values('SOIL_MOISTURE','%',?) returning id")) {
      q.setLong(1,zone);try(var row=q.executeQuery()){row.next();sensor=row.getLong(1);}
     }
     // 193 points over exactly 48h, one every 15m; last=66, slope=-0.5 points/h, lower=60 =>12h.
     // Live default expected interval is 60m: coverage capped at 1. Fixed-clock unit tests use 49 hourly points.
     try(var q=db.prepareStatement("insert into sensor_reading(sensor_id,value,record_at) values(?,?,?)")) {
      for(int i=code.equals(DRY)?-192:-1;i<=0;i++) {
       q.setLong(1,sensor);q.setDouble(2,66-i*.125);q.setTimestamp(3,Timestamp.from(now.plusSeconds(i*900L)));q.addBatch();
      }q.executeBatch();
     }
    }
    String password=System.getenv("MOISTURE_TEST_PASSWORD");
    if(password==null||password.length()<16)throw new IllegalStateException("Provide random test password via env");
    try(var q=db.prepareStatement("insert into app_user(email,password_hash,role,created_at,enabled) values(?,?,'ADMIN',current_timestamp,true)")) {
     q.setString(1,EMAIL);q.setString(2,new BCryptPasswordEncoder().encode(password));q.executeUpdate();
    }
    out.put("farmId",farm);out.put("lastReadingAt",now.toString());out.put("dryPoints",193);out.put("sparsePoints",2);
    out.put("expectedSlopePerHour",-.5);out.put("expectedHoursToLower",12);out.put("expectedProjectedAt",now.plusSeconds(43200).toString());
   } else if(args[0].equals("messages")) {
    var messages=new ArrayList<Map<String,Object>>();
    try(var q=db.prepareStatement("select m.conversation_id,m.model_used,m.tools_used from agent_message m join agent_conversation c on c.id=m.conversation_id join app_user u on u.id=c.user_id where u.email=? and m.role='ASSISTANT' order by m.created_at")) {
     q.setString(1,EMAIL);try(var rows=q.executeQuery()){while(rows.next()) messages.add(Map.of("conversationId",rows.getString(1),"modelUsed",rows.getString(2),"toolsUsed",new ObjectMapper().readTree(rows.getString(3))));}
    }out.put("assistantMessages",messages);
   } else if(args[0].equals("cleanup")) {
    // Exact fixture identifiers only. Descendants are deleted before parents in one transaction.
    String user="select id from app_user where email='"+EMAIL+"'";
    String zone="select z.id from zone z join farm f on f.id=z.farm_id where f.name='"+FARM+"' and z.code in ('"+DRY+"','"+SPARSE+"')";
    out.put("messagesDeleted",db.createStatement().executeUpdate("delete from agent_message where conversation_id in(select id from agent_conversation where user_id in("+user+"))"));
    db.createStatement().executeUpdate("delete from agent_conversation where user_id in("+user+")");
    db.createStatement().executeUpdate("delete from refresh_token where user_id in("+user+")");
    out.put("usersDeleted",db.createStatement().executeUpdate("delete from app_user where email='"+EMAIL+"'"));
    db.createStatement().executeUpdate("delete from alert where zone_id in("+zone+")");
    db.createStatement().executeUpdate("delete from care_log where zone_id in("+zone+")");
    out.put("readingsDeleted",db.createStatement().executeUpdate("delete from sensor_reading where sensor_id in(select id from sensor where zone_id in("+zone+"))"));
    db.createStatement().executeUpdate("delete from sensor where zone_id in("+zone+")");
    db.createStatement().executeUpdate("delete from tree where zone_id in("+zone+")");
    out.put("zonesDeleted",db.createStatement().executeUpdate("delete from zone where id in("+zone+")"));
    db.createStatement().executeUpdate("delete from farm where name='"+FARM+"'");
    try(var row=db.createStatement().executeQuery("select count(*) from zone where code in ('"+DRY+"','"+SPARSE+"')")){row.next();out.put("remainingTestZones",row.getInt(1));}
   } else throw new IllegalArgumentException("seed, messages or cleanup only");
   db.commit();System.out.println(new ObjectMapper().writeValueAsString(out));
  }
 }
}
