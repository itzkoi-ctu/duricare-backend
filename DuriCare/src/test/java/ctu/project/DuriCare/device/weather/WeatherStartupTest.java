package ctu.project.DuriCare.device.weather;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import javax.sql.DataSource;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class WeatherStartupTest {
    @Test void defaultOffCreatesNoDatabaseClientWorkerOrTableProbe(){
        DataSource source=mock(DataSource.class);
        new ApplicationContextRunner().withUserConfiguration(WeatherConfiguration.class,WeatherSettings.class)
                .withBean(DataSource.class,()->source).run(c->{
                    assertNull(c.getStartupFailure());assertFalse(c.getBean(WeatherSettings.class).history());
                    assertTrue(c.getBeansOfType(WeatherDatabase.class).isEmpty());
                    assertTrue(c.getBeansOfType(WeatherWorker.class).isEmpty());
                    assertTrue(c.getBeansOfType(IWeatherHistoryService.class).isEmpty());
                    verifyNoInteractions(source);
                });
    }
    @Test void eachDependentFlagWithoutHistoryFailsBeforeAnyConnection(){
        for(String flag:new String[]{"collector","backfill","ai-evidence"}){
            DataSource source=mock(DataSource.class);
            new ApplicationContextRunner().withUserConfiguration(WeatherConfiguration.class,WeatherSettings.class)
                    .withBean(DataSource.class,()->source).withPropertyValues("weather."+flag+".enabled=true")
                    .run(c->{assertNotNull(c.getStartupFailure());verifyNoInteractions(source);});
        }
    }
    @Test void noNewJpaEntityCanReachAutomaticDdl()throws Exception{
        try(var files=java.nio.file.Files.list(java.nio.file.Path.of("src/main/java/ctu/project/DuriCare/device/weather"))){
            for(var p:files.filter(p->p.toString().endsWith(".java")).toList())assertFalse(java.nio.file.Files.readString(p).contains("@Entity"),p.toString());
        }
        String config=java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/application.yml"));
        assertTrue(config.contains("ddl-auto: validate"));assertTrue(config.contains("mode: never"));
        for(String flag:new String[]{"HISTORY","COLLECTOR","BACKFILL","AI_EVIDENCE"})assertTrue(config.contains("${WEATHER_"+flag+"_ENABLED:false}"));
    }
}
