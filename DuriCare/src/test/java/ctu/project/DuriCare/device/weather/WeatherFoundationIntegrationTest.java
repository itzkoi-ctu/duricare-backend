package ctu.project.DuriCare.device.weather;

import ctu.project.DuriCare.testing.IsolatedDatabaseTest;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

@IsolatedDatabaseTest
class WeatherFoundationIntegrationTest {
    static WeatherTestDatabase fixture;
    @BeforeAll static void setup()throws Exception{fixture=new WeatherTestDatabase();}
    @Test void catalogAndLowPrivilegeRuntimeAreReady(){assertDoesNotThrow(()->WeatherCatalog.requireReady(fixture.db));assertFalse(fixture.db.jdbc.queryForObject("SELECT rolsuper OR rolbypassrls OR rolcreaterole FROM pg_roles WHERE rolname=current_user",Boolean.class));}
    @Test void oldWriterCoordinateEditsAdvanceRevisionIncludingAtoBtoA(){
        long id=fixture.farm();var repo=new WeatherAcquisitionRepository(fixture.db);
        var first=fixture.db.tx(()->repo.currentLocation(id,true));assertEquals(1,first.revision());assertFalse(first.enrolled());
        fixture.db.jdbc.update("UPDATE "+fixture.schema+".farm SET latitude=11 WHERE id=?",id);fixture.db.jdbc.update("UPDATE "+fixture.schema+".farm SET latitude=10 WHERE id=?",id);
        var third=fixture.db.tx(()->repo.currentLocation(id,true));assertEquals(3,third.revision());assertNotEquals(first.id(),third.id());assertEquals(first.latitude(),third.latitude());
        assertThrows(org.springframework.dao.DataAccessException.class,()->fixture.db.jdbc.update("UPDATE "+fixture.schema+".farm SET weather_location_revision=1 WHERE id=?",id));
    }
    @Test void runtimeCannotMutateAuditOrDropFunctions(){
        assertThrows(org.springframework.dao.DataAccessException.class,()->fixture.db.jdbc.update("DELETE FROM "+fixture.schema+".wx_capture"));
        assertThrows(org.springframework.dao.DataAccessException.class,()->fixture.db.jdbc.execute("ALTER TABLE "+fixture.schema+".wx_capture ADD COLUMN bypass int"));
        assertThrows(org.springframework.dao.DataAccessException.class,()->fixture.db.jdbc.update("DELETE FROM "+fixture.schema+".wx_query_snapshot"));
        assertEquals(0,fixture.db.jdbc.queryForObject("SELECT "+fixture.schema+".wx_expire_query_snapshots()",Integer.class));
    }
    @Test void catalogDefaultAndPrivilegeDriftFailClosed()throws Exception{
        try(var other=new WeatherTestDatabase()){
            other.admin("GRANT DELETE ON @.wx_capture TO test_wx_runtime");assertThrows(WeatherFailure.class,()->WeatherCatalog.requireReady(other.db));
        }
        try(var other=new WeatherTestDatabase()){
            other.admin("ALTER TABLE @.wx_job ALTER COLUMN next_chunk SET DEFAULT 1");assertThrows(WeatherFailure.class,()->WeatherCatalog.requireReady(other.db));
        }
    }
    @Test void addingWeatherAuditDoesNotBlockExistingFarmDelete(){long farm=fixture.farm();var repo=new WeatherAcquisitionRepository(fixture.db);fixture.db.tx(()->repo.currentLocation(farm,true));assertEquals(1,fixture.db.jdbc.update("DELETE FROM "+fixture.schema+".farm WHERE id=?",farm));}
}
