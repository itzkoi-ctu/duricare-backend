package ctu.project.DuriCare.device.service;

import com.zaxxer.hikari.*;
import ctu.project.DuriCare.auth.*;
import ctu.project.DuriCare.auth.Role;
import ctu.project.DuriCare.device.alert.ThresholdPolicy;
import ctu.project.DuriCare.device.dto.*;
import ctu.project.DuriCare.device.entity.*;
import ctu.project.DuriCare.device.enums.*;
import ctu.project.DuriCare.device.repository.*;
import ctu.project.DuriCare.testing.*;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.*;
import org.springframework.context.annotation.*;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.jpa.*;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.*;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

/** Real PostgreSQL/JPA/Hikari with only overview beans; no app schedulers or providers. */
@IsolatedDatabaseTest
class OverviewWeatherPoolIntegrationTest {
    static final String SCHEMA="test_weather_"+UUID.randomUUID().toString().replace("-","");
    static AnnotationConfigApplicationContext context;
    static HikariDataSource pool;
    static BlockingWeather weather;
    static Long farmId;
    static CurrentUserContext users;
    @Configuration(proxyBeanMethods=false)
    @EnableTransactionManagement
    @EnableJpaRepositories(basePackages={"ctu.project.DuriCare.device.repository","ctu.project.DuriCare.device.iotlab"})
    @Import({OverviewService.class,OverviewDatabaseReader.class,CurrentUserContext.class,ThresholdPolicy.class})
    static class Model { }
    @BeforeAll static void setup()throws Exception{
        TestDatabaseGuard.validateConfigured();try(var c=TestDatabaseGuard.connection();var s=c.createStatement()){s.execute("CREATE SCHEMA "+SCHEMA);}
        var config=new HikariConfig();config.setJdbcUrl(System.getenv("IOTLAB_TEST_DB_URL"));config.setUsername(System.getenv("IOTLAB_TEST_DB_USERNAME"));config.setPassword(System.getenv("IOTLAB_TEST_DB_PASSWORD"));config.setMaximumPoolSize(2);config.setMinimumIdle(2);config.setConnectionTimeout(1500);config.setPoolName("TEST-weather-two-connections");
        pool=new HikariDataSource(config);context=new AnnotationConfigApplicationContext();
        context.registerBean("dataSource",HikariDataSource.class,()->pool);
        context.registerBean("entityManagerFactory",LocalContainerEntityManagerFactoryBean.class,()->{var f=new LocalContainerEntityManagerFactoryBean();f.setDataSource(pool);f.setJpaVendorAdapter(new HibernateJpaVendorAdapter());f.setPackagesToScan("ctu.project.DuriCare");f.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto","create","hibernate.default_schema",SCHEMA,"hibernate.physical_naming_strategy","org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy"));return f;});
        context.registerBean("transactionManager",PlatformTransactionManager.class,()->new JpaTransactionManager(context.getBean(EntityManagerFactory.class)));
        weather=new BlockingWeather();context.registerBean("weatherService",WeatherService.class,()->weather);context.register(Model.class);context.refresh();users=context.getBean(CurrentUserContext.class);
        new TransactionTemplate(context.getBean(PlatformTransactionManager.class)).executeWithoutResult(s->{
            var farm=Farm.builder().name("TEST weather farm").latitude(10.0).longitude(105.0).build();context.getBean(FarmRepository.class).saveAndFlush(farm);farmId=farm.getId();
            var zone=Zone.builder().code("TEST-WEATHER").name("TEST zone").farm(farm).build();context.getBean(ZoneRepository.class).saveAndFlush(zone);
            var tree=new Tree();tree.setZone(zone);tree.setVariety("TEST variety");tree.setGrowthStage(GrowthStage.values()[0]);context.getBean(TreeRepository.class).saveAndFlush(tree);
            var sensor=new Sensor();sensor.setZone(zone);sensor.setType(SensorType.TEMPERATURE);sensor.setUnit("C");context.getBean(SensorRepository.class).saveAndFlush(sensor);
            var row=new SensorReading();row.setSensor(sensor);row.setValue(29.0);row.setRecordAt(Instant.now());context.getBean(SensorReadingRepository.class).saveAndFlush(row);
        });
    }
    @AfterAll static void stop(){if(context!=null)context.close();if(pool!=null)pool.close();}
    static class BlockingWeather extends WeatherService {
        volatile CountDownLatch entered=new CountDownLatch(0),release=new CountDownLatch(0);
        @Override public WeatherResponse getForLocation(Location location){
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
            assertEquals(farmId,location.farmId());assertEquals(10.0,location.latitude());entered.countDown();
            try{assertTrue(release.await(8,TimeUnit.SECONDS));}catch(InterruptedException e){Thread.currentThread().interrupt();throw new AssertionError(e);}
            return new WeatherResponse(28.0,70.0,1,0,0.0,Instant.parse("2026-11-13T00:00:00Z"),WeatherResponse.DEFAULT_SOURCE);
        }
    }
    private OverviewResponse overview(boolean osiv){
        var emf=context.getBean(EntityManagerFactory.class);var em=osiv?emf.createEntityManager():null;
        if(em!=null)TransactionSynchronizationManager.bindResource(emf,new EntityManagerHolder(em));
        try(var scope=users.systemFarm(farmId)){return context.getBean(OverviewService.class).getOverview(farmId,24);}
        finally{if(em!=null){TransactionSynchronizationManager.unbindResource(emf);em.close();}}
    }
    @Test void sixWaitingOverviewsReleaseTwoConnectionPoolWithOsivOnAndOff()throws Exception{
        weather.entered=new CountDownLatch(6);weather.release=new CountDownLatch(1);var executor=Executors.newFixedThreadPool(6);var results=new ArrayList<Future<OverviewResponse>>();
        try{
            for(int i=0;i<6;i++){boolean osiv=i%2==0;results.add(executor.submit(()->overview(osiv)));}
            assertTrue(weather.entered.await(6,TimeUnit.SECONDS),"Every request reached weather after DB assembly");
            assertEquals(0,pool.getHikariPoolMXBean().getActiveConnections());assertEquals(2,pool.getHikariPoolMXBean().getIdleConnections());
            var jdbc=new JdbcTemplate(pool);assertEquals(1,jdbc.queryForObject("SELECT 1",Integer.class));
            try(var c=pool.getConnection();var s=c.createStatement();var r=s.executeQuery("SELECT count(*) FROM "+SCHEMA+".farm")){assertTrue(r.next());assertEquals(1,r.getInt(1));}
            assertEquals(0,pool.getHikariPoolMXBean().getThreadsAwaitingConnection());
            weather.release.countDown();for(var pending:results){var dto=pending.get(3,TimeUnit.SECONDS);assertEquals("TEST weather farm",dto.farmName());assertEquals(29.0,dto.zones().get(0).metrics().temperature().value());assertEquals("TEST variety",dto.zones().get(0).variety());assertEquals(28.0,dto.weather().temperature());}
        }finally{weather.release.countDown();executor.shutdownNow();assertTrue(executor.awaitTermination(3,TimeUnit.SECONDS));}
    }
    @Test void outerTransactionIsRejectedBeforeWeatherWithoutSuspension(){
        weather.entered=new CountDownLatch(1);weather.release=new CountDownLatch(0);
        new TransactionTemplate(context.getBean(PlatformTransactionManager.class)).executeWithoutResult(s->{
            var jdbc=new JdbcTemplate(pool);assertEquals(1,jdbc.queryForObject("SELECT 1",Integer.class));
            assertThrows(IllegalTransactionStateException.class,()->overview(false));assertEquals(1,weather.entered.getCount());
        });assertEquals(0,pool.getHikariPoolMXBean().getActiveConnections());
    }
    @Test void alreadyConnectedRequestSessionIsRejectedAndRestoredInsteadOfHiddenAcrossWeather(){
        weather.entered=new CountDownLatch(1);weather.release=new CountDownLatch(0);
        var emf=context.getBean(EntityManagerFactory.class);var em=emf.createEntityManager();var holder=new EntityManagerHolder(em);
        TransactionSynchronizationManager.bindResource(emf,holder);
        try(var scope=users.systemFarm(farmId)){
            em.createNativeQuery("SELECT 1").getSingleResult();assertEquals(1,pool.getHikariPoolMXBean().getActiveConnections());
            assertThrows(IllegalTransactionStateException.class,()->context.getBean(OverviewService.class).getOverview(farmId,null));
            assertSame(holder,TransactionSynchronizationManager.getResource(emf));assertEquals(1,weather.entered.getCount());
        }finally{TransactionSynchronizationManager.unbindResource(emf);em.close();}
        assertEquals(0,pool.getHikariPoolMXBean().getActiveConnections());
    }
    @Test void foreignFarmAndExpertDeniedBeforeWeatherAndDtoSerializationNeedsNoSession(){
        weather.entered=new CountDownLatch(1);weather.release=new CountDownLatch(0);
        try(var scope=users.systemFarm(farmId+1)){assertThrows(ForbiddenException.class,()->context.getBean(OverviewService.class).getOverview(farmId,null));}
        try(var scope=users.withIdentity(new CurrentUserContext.Identity("test-expert@example.invalid",Role.EXPERT,null,false))){assertThrows(ForbiddenException.class,()->context.getBean(OverviewService.class).getOverview(farmId,null));}
        assertEquals(1,weather.entered.getCount());var dto=overview(false);assertDoesNotThrow(()->new tools.jackson.databind.ObjectMapper().writeValueAsString(dto));assertEquals(0,pool.getHikariPoolMXBean().getActiveConnections());
    }
}
