import com.zaxxer.hikari.*;
import org.springframework.orm.jpa.*;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import ctu.project.DuriCare.device.entity.*;
import ctu.project.DuriCare.device.enums.SensorType;
import java.util.*;
import java.time.*;

/** Separate JVM, exact baseline/candidate application classes, no Boot/providers/schedulers. */
public class WeatherArtifactProbe {
 public static void main(String[] args)throws Exception{
  String url=System.getenv("WX_ARTIFACT_URL"),schema=System.getenv("WX_ARTIFACT_SCHEMA"),mode=args[0];
  if(!"true".equals(System.getenv("WEATHER_DISPOSABLE_PG"))||!url.matches("jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/weather_history_test")||!schema.matches("test_wx_artifact_[a-f0-9]+"))throw new IllegalStateException("Owned disposable guard");
  boolean create=mode.equals("create");var c=new HikariConfig();c.setJdbcUrl(url);c.setUsername(create?"test_wx_admin":"test_wx_runtime");c.setPassword(create?"TEST_ONLY_WX_ADMIN":"TEST_ONLY_WX_RUNTIME");c.setMaximumPoolSize(2);c.setMinimumIdle(1);if(create)c.setConnectionInitSql("SET ROLE test_wx_owner");
  try(var source=new HikariDataSource(c)){
   var factory=new LocalContainerEntityManagerFactoryBean();factory.setDataSource(source);factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());factory.setPackagesToScan("ctu.project.DuriCare");factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto",create?"create":"validate","hibernate.default_schema",schema,"hibernate.physical_naming_strategy","org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy"));factory.afterPropertiesSet();
   var emf=factory.getObject();var em=emf.createEntityManager();try{
    em.getTransaction().begin();
    if(create){var farm=Farm.builder().name("TEST artifact farm").latitude(10.0).longitude(105.0).build();em.persist(farm);var zone=Zone.builder().farm(farm).code("TEST-ARTIFACT").name("TEST artifact zone").build();em.persist(zone);var sensor=new Sensor();sensor.setZone(zone);sensor.setType(SensorType.TEMPERATURE);sensor.setUnit("C");em.persist(sensor);var reading=new SensorReading();reading.setSensor(sensor);reading.setValue(29.125);reading.setRecordAt(Instant.parse("2026-11-01T00:00:00Z"));em.persist(reading);}
    else{var farm=em.find(Farm.class,1L);if(farm==null||!farm.getName().equals("TEST artifact farm"))throw new AssertionError("Legacy farm changed");var reading=em.find(SensorReading.class,1L);if(reading==null||reading.getValue()!=29.125||!reading.getRecordAt().equals(Instant.parse("2026-11-01T00:00:00Z")))throw new AssertionError("Legacy reading changed");if(mode.equals("update"))farm.setLatitude(farm.getLatitude()+1.0);}
    em.getTransaction().commit();System.out.println("WEATHER_ARTIFACT_PROBE_PASS "+mode);
   }finally{em.close();emf.close();factory.destroy();}
  }
 }
}
