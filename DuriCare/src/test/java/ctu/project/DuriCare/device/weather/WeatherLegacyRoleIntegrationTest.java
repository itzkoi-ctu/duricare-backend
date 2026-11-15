package ctu.project.DuriCare.device.weather;

import ctu.project.DuriCare.testing.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@IsolatedDatabaseTest
class WeatherLegacyRoleIntegrationTest {
    @Test void startupBindsExplicitOptInAndHistoryOffDoesNotReadSchema()throws Exception{
        var db=legacy(true);
        var source=new DriverManagerDataSource(System.getenv("IOTLAB_TEST_DB_URL"),"postgres","TEST_ONLY_LEGACY_POSTGRES");
        var runner=new org.springframework.boot.test.context.runner.ApplicationContextRunner()
                .withUserConfiguration(WeatherConfiguration.class,WeatherSettings.class)
                .withBean(javax.sql.DataSource.class,()->source)
                .withBean(ctu.project.DuriCare.auth.CurrentUserContext.class,()->new ctu.project.DuriCare.auth.CurrentUserContext(org.mockito.Mockito.mock(ctu.project.DuriCare.device.repository.ZoneRepository.class)))
                .withBean(ctu.project.DuriCare.auth.JwtService.class,()->org.mockito.Mockito.mock(ctu.project.DuriCare.auth.JwtService.class))
                .withPropertyValues("spring.jpa.properties.hibernate.default_schema="+db.schema);
        runner.withPropertyValues("weather.database.allow-legacy-postgres=true").run(c->{assertNull(c.getStartupFailure());assertTrue(c.getBeansOfType(WeatherDatabase.class).isEmpty());});
        runner.withPropertyValues("weather.history.enabled=true").run(c->assertNotNull(c.getStartupFailure()));
        runner.withPropertyValues("weather.history.enabled=true","weather.database.allow-legacy-postgres=true").run(c->{assertNull(c.getStartupFailure());assertNotNull(c.getBean(IWeatherHistoryService.class));});
    }
    WeatherDatabase legacy(boolean expand) throws Exception {
        String schema="test_wx_compat_"+UUID.randomUUID().toString().replace("-","");
        try(var c=TestDatabaseGuard.connection();var s=c.createStatement()){
            s.execute("SET ROLE postgres;CREATE SCHEMA "+schema+" AUTHORIZATION postgres;CREATE TABLE "+schema+".farm(id bigint PRIMARY KEY,latitude double precision,longitude double precision);INSERT INTO "+schema+".farm VALUES(1,10,105);RESET ROLE");
            if(expand)s.execute(WeatherCatalog.resource("weather-history-expansion.sql").replace("__SCHEMA__",schema).replace("__OWNER__","postgres").replace("__RUNTIME__","duricare_runtime"));
        }
        return new WeatherDatabase(new DriverManagerDataSource(System.getenv("IOTLAB_TEST_DB_URL"),"postgres","TEST_ONLY_LEGACY_POSTGRES"),schema);
    }
    @Test void explicitExceptionAcceptsExistingElevatedOwnerButDefaultStillRejects()throws Exception{
        var db=legacy(true);
        assertTrue(db.jdbc.queryForObject("SELECT rolcreaterole AND rolbypassrls AND NOT rolsuper FROM pg_roles WHERE rolname=current_user",Boolean.class));
        assertThrows(WeatherFailure.class,()->WeatherCatalog.requireReady(db));
        assertDoesNotThrow(()->WeatherCatalog.requireReady(db,true));
        assertEquals(10.0,db.jdbc.queryForObject("SELECT latitude FROM "+db.table("farm")+" WHERE id=1",Double.class));
        var acquisitions=new WeatherAcquisitionRepository(db);
        var jobs=new WeatherJobRepository(db,acquisitions);
        assertTrue(jobs.enroll(1,1,true).enrolled());
        db.jdbc.update("UPDATE "+db.table("farm")+" SET latitude=11 WHERE id=1");
        assertEquals(2L,db.jdbc.queryForObject("SELECT weather_location_revision FROM "+db.table("farm")+" WHERE id=1",Long.class));
        assertDoesNotThrow(()->WeatherCatalog.requireReady(db,true));
    }
    @Test void exceptionStillRejectsMissingExpansion()throws Exception{
        var db=legacy(false);assertThrows(WeatherFailure.class,()->WeatherCatalog.requireReady(db,true));
        assertEquals(0,db.jdbc.queryForObject("SELECT count(*) FROM pg_tables WHERE schemaname=? AND tablename LIKE 'wx_%'",Integer.class,db.schema));
    }
    @Test void exceptionStillRejectsCatalogAndRestrictedRoleAclDrift()throws Exception{
        var db=legacy(true);db.jdbc.execute("ALTER TABLE "+db.table("wx_job")+" ALTER COLUMN next_chunk SET DEFAULT 9");
        assertThrows(WeatherFailure.class,()->WeatherCatalog.requireReady(db,true));
        var acl=legacy(true);acl.jdbc.execute("GRANT DELETE ON "+acl.table("wx_capture")+" TO duricare_runtime");
        assertThrows(WeatherFailure.class,()->WeatherCatalog.requireReady(acl,true));
    }
    @Test void exceptionDoesNotPermitAnotherElevatedRole()throws Exception{
        try(var f=new WeatherTestDatabase()){
            var source=new DriverManagerDataSource(System.getenv("IOTLAB_TEST_DB_URL"),System.getenv("IOTLAB_TEST_DB_USERNAME"),System.getenv("IOTLAB_TEST_DB_PASSWORD"));
            var elevated=new WeatherDatabase(source,f.schema);
            assertTrue(elevated.jdbc.queryForObject("SELECT rolcreaterole FROM pg_roles WHERE rolname=current_user",Boolean.class));
            assertThrows(WeatherFailure.class,()->WeatherCatalog.requireReady(elevated,true));
        }
    }
}
