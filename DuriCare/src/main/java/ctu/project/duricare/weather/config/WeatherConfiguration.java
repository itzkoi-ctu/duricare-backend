package ctu.project.duricare.weather.config;

import java.time.Clock;
import javax.sql.DataSource;

import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;

import ctu.project.duricare.assistant.tool.WeatherEvidenceTool;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.identity.security.JwtService;
import ctu.project.duricare.weather.client.WeatherHttpClient;
import ctu.project.duricare.weather.repository.WeatherAcquisitionRepository;
import ctu.project.duricare.weather.repository.WeatherCatalog;
import ctu.project.duricare.weather.repository.WeatherDatabase;
import ctu.project.duricare.weather.repository.WeatherJobRepository;
import ctu.project.duricare.weather.repository.WeatherQueryRepository;
import ctu.project.duricare.weather.repository.WeatherQuerySnapshots;
import ctu.project.duricare.weather.service.IWeatherHistoryService;
import ctu.project.duricare.weather.service.WeatherCursor;
import ctu.project.duricare.weather.service.WeatherHistoryService;
import ctu.project.duricare.weather.worker.WeatherWorker;

/** No weather JDBC bean, catalog query, client or worker exists while history is OFF. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "weather.history.enabled", havingValue = "true")
public class WeatherConfiguration {
    @Bean
    WeatherDatabase weatherDatabase(DataSource source,
            PlatformTransactionManager transactionManager,
            @Value("${spring.jpa.properties.hibernate.default_schema:public}") String schema,
            @Value("${weather.database.allow-legacy-postgres:false}") boolean allowLegacyPostgres) {
        var db = new WeatherDatabase(source, schema, transactionManager);
        WeatherCatalog.requireReady(db, allowLegacyPostgres);
        if (allowLegacyPostgres) {
            LoggerFactory.getLogger(WeatherConfiguration.class).warn(
                    "WEATHER legacy postgres compatibility configured; elevated database privileges remain in effect");
        }
        return db;
    }
    @Bean
    WeatherAcquisitionRepository weatherAcquisitions(WeatherDatabase db) {
        return new WeatherAcquisitionRepository(db);
    }
    @Bean
    WeatherJobRepository weatherJobs(WeatherDatabase db, WeatherAcquisitionRepository acquisitions) {
        return new WeatherJobRepository(db, acquisitions);
    }
    @Bean
    WeatherQueryRepository weatherQueries(WeatherDatabase db) {
        return new WeatherQueryRepository(db);
    }
    @Bean
    WeatherCursor weatherCursor(JwtService jwt) {
        return new WeatherCursor(jwt);
    }
    @Bean
    WeatherQuerySnapshots weatherQuerySnapshots(WeatherDatabase db, WeatherQueryRepository queries,
            WeatherCursor cursor) {
        return new WeatherQuerySnapshots(db, queries, cursor);
    }
    @Bean
    IWeatherHistoryService weatherHistoryService(WeatherSettings settings, CurrentUserContext users, WeatherDatabase db,
            WeatherAcquisitionRepository acquisitions, WeatherQueryRepository queries, WeatherQuerySnapshots snapshots,
            WeatherCursor cursor, WeatherJobRepository jobs) {
        return new WeatherHistoryService(settings, users, db, acquisitions, queries, snapshots, cursor, jobs);
    }
    @Bean
    @ConditionalOnProperty(name = "weather.ai-evidence.enabled", havingValue = "true")
    WeatherEvidenceTool weatherEvidenceTool(CurrentUserContext users, ZoneRepository zones,
            IWeatherHistoryService service) {
        return new WeatherEvidenceTool(users, zones, service);
    }
    @Bean
    @ConditionalOnExpression("${weather.collector.enabled:false} or ${weather.backfill.enabled:false}")
    WeatherWorker weatherWorker(WeatherSettings settings, WeatherJobRepository jobs) {
        return new WeatherWorker(settings, jobs, new WeatherHttpClient(Clock.systemUTC()), Clock.systemUTC());
    }
    @Bean
    WeatherSnapshotCleanup weatherSnapshotCleanup(WeatherDatabase db) {
        return new WeatherSnapshotCleanup(db);
    }
    static final class WeatherSnapshotCleanup {
        private final WeatherDatabase db;
        WeatherSnapshotCleanup(WeatherDatabase db) {
            this.db = db;
        }
        @Scheduled(fixedDelay = 60000, initialDelay = 60000)
        public void sweep() {
            try {
                db.tx(() -> db.jdbc.queryForObject("SELECT " + db.schema + ".wx_expire_query_snapshots()", Long.class));
            } catch (RuntimeException unavailable) {
                /* Bounded retained rows; no auto-repair or eviction. */}
        }
    }
}
