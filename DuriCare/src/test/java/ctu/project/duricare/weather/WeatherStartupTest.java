package ctu.project.duricare.weather;

import java.nio.file.Files;
import java.nio.file.Path;
import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import ctu.project.duricare.weather.config.WeatherConfiguration;
import ctu.project.duricare.weather.config.WeatherSettings;
import ctu.project.duricare.weather.repository.WeatherDatabase;
import ctu.project.duricare.weather.service.IWeatherHistoryService;
import ctu.project.duricare.weather.worker.WeatherWorker;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.endsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class WeatherStartupTest {
    @Test
    void defaultOffCreatesNoDatabaseClientWorkerOrTableProbe() {
        DataSource source = mock(DataSource.class);
        new ApplicationContextRunner().withUserConfiguration(WeatherConfiguration.class, WeatherSettings.class)
                .withBean(DataSource.class, () -> source).run(c -> {
                    assertNull(c.getStartupFailure());
                    assertFalse(c.getBean(WeatherSettings.class).history());
                    assertTrue(c.getBeansOfType(WeatherDatabase.class).isEmpty());
                    assertTrue(c.getBeansOfType(WeatherWorker.class).isEmpty());
                    assertTrue(c.getBeansOfType(IWeatherHistoryService.class).isEmpty());
                    verifyNoInteractions(source);
                });
    }
    @Test
    void eachDependentFlagWithoutHistoryFailsBeforeAnyConnection() {
        for (String flag : new String[]{"collector", "backfill", "ai-evidence"}) {
            DataSource source = mock(DataSource.class);
            new ApplicationContextRunner().withUserConfiguration(WeatherConfiguration.class, WeatherSettings.class)
                    .withBean(DataSource.class, () -> source).withPropertyValues("weather." + flag + ".enabled=true")
                    .run(c -> {
                        assertNotNull(c.getStartupFailure());
                        verifyNoInteractions(source);
                    });
        }
    }
    @Test
    void noNewJpaEntityCanReachAutomaticDdl() throws Exception {
        try (var files = Files.list(Path.of("src/main/java/ctu/project/duricare/device/weather"))) {
            for (var p : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                assertFalse(Files.readString(p).contains("@Entity"), p.toString());
            }
        }
        String config = Files.readString(Path.of("src/main/resources/application.yml"));
        assertTrue(config.contains("ddl-auto: validate"));
        assertTrue(config.contains("mode: never"));
        for (String flag : new String[]{"HISTORY", "COLLECTOR", "BACKFILL", "AI_EVIDENCE"}) {
            assertTrue(config.contains("${WEATHER_" + flag + "_ENABLED:false}"));
        }
    }
}
