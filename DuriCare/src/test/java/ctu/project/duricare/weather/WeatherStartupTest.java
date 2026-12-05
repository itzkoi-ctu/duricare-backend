package ctu.project.duricare.weather;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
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
import static org.junit.jupiter.api.Assertions.assertThrows;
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
        assertNoJpaEntities(Path.of("src/main/java/ctu/project/duricare/weather"));
        String config = Files.readString(Path.of("src/main/resources/application.yml"));
        assertTrue(config.contains("ddl-auto: validate"));
        assertTrue(config.contains("mode: never"));
        for (String flag : new String[]{"HISTORY", "COLLECTOR", "BACKFILL", "AI_EVIDENCE"}) {
            assertTrue(config.contains("${WEATHER_" + flag + "_ENABLED:false}"));
        }
    }

    @Test
    void entityGuardRejectsMissingSourceDirectory(@TempDir Path temp) {
        assertThrows(AssertionError.class, () -> assertNoJpaEntities(temp.resolve("missing")));
    }

    @Test
    void entityGuardRejectsEmptySourceDirectory(@TempDir Path temp) {
        assertThrows(AssertionError.class, () -> assertNoJpaEntities(temp));
    }

    @Test
    void entityGuardRejectsEntityInNestedPackage(@TempDir Path temp) throws IOException {
        Path nested = Files.createDirectories(temp.resolve("repository"));
        Files.writeString(nested.resolve("UnexpectedEntity.java"), "@Entity class UnexpectedEntity {}");
        assertThrows(AssertionError.class, () -> assertNoJpaEntities(temp));
    }

    private static void assertNoJpaEntities(Path sourceRoot) throws IOException {
        assertTrue(Files.isDirectory(sourceRoot), "Weather source directory is missing: " + sourceRoot);
        try (var files = Files.walk(sourceRoot)) {
            var javaSources = files.filter(Files::isRegularFile)
                    .filter(path -> path.toString().endsWith(".java")).toList();
            assertFalse(javaSources.isEmpty(), "Weather source tree contains no Java files: " + sourceRoot);
            for (Path source : javaSources) {
                assertFalse(Files.readString(source).contains("@Entity"), source.toString());
            }
        }
    }
}
