package ctu.project.duricare.telemetry.mqtt.service;

import org.springframework.beans.factory.annotation.Autowired;
import ctu.project.duricare.telemetry.source.repository.ZoneSourceDatabase;
import ctu.project.duricare.telemetry.source.repository.ZoneSourceCatalog;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Component;

import ctu.project.duricare.farm.layout.config.FarmVisualSettings;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.mqtt.config.MqttSoilSettings;
import ctu.project.duricare.telemetry.mqtt.dto.MqttSoilMetric;
import ctu.project.duricare.telemetry.mqtt.exception.MqttSoilFailure;
import ctu.project.duricare.telemetry.mqtt.repository.MqttSoilCatalog;
import ctu.project.duricare.telemetry.mqtt.repository.MqttSoilRepository;
import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.config.ZoneSourceSettings;

/** One eligibility boundary shared by registration/discovery/configuration and acquisition. */
@Component
public class MqttSoilPolicy implements InitializingBean {
    private final MqttSoilSettings settings;
    private final SourceIdentityProperties identity;
    private final ZoneSourceSettings zoneSource;
    private final FarmVisualSettings visual;
    private final MqttSoilCatalog catalog;
    private final MqttSoilRepository repository;
    private final ZoneSourceDatabase sourceDatabase;
    private final ZoneSourceCatalog sourceCatalog;
    private volatile boolean startupVerified;

    @Autowired
    public MqttSoilPolicy(MqttSoilSettings settings, SourceIdentityProperties identity, ZoneSourceSettings zoneSource,
            FarmVisualSettings visual, MqttSoilCatalog catalog, MqttSoilRepository repository,
            ZoneSourceDatabase sourceDatabase, ZoneSourceCatalog sourceCatalog) {
        this.settings = settings;
        this.identity = identity;
        this.zoneSource = zoneSource;
        this.visual = visual;
        this.catalog = catalog;
        this.repository = repository;
        this.sourceDatabase = sourceDatabase;
        this.sourceCatalog = sourceCatalog;
    }


    @Override
    public void afterPropertiesSet() {
        if (settings.enabled()) {
            requireConfiguration();
            catalog.requireReady();
            sourceDatabase.transaction(true, () -> {
                sourceCatalog.requireReady();
                return null;
            });
            startupVerified = true;
        }
    }

    public boolean enabled() { return settings.enabled(); }

    /** Full catalog verification belongs to startup. Per-observation routing and write locks remain live. */
    public void requireReady() {
        requireConfiguration();
        if (!startupVerified) {
            throw new MqttSoilFailure(503, "MS_SCHEMA_NOT_READY");
        }
    }

    private void requireConfiguration() {
        if (!enabled()) {
            throw new MqttSoilFailure(503, "MS_DISABLED");
        }
        if (!identity.metadataEnabled() || !zoneSource.enabled() || !visual.enabled()) {
            throw new MqttSoilFailure(503, "MS_SOURCE_CONFIG_DISABLED");
        }
        if (identity.scopedWriterEnabled()) {
            throw new MqttSoilFailure(503, "MS_SCOPED_MODE_UNREVIEWED");
        }
    }

    public boolean ready() {
        if (!enabled()) {
            return false;
        }
        try {
            requireReady();
            return true;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    public boolean supports(SensorType type) {
        return type == SensorType.TEMPERATURE || type == SensorType.HUMIDITY || type == SensorType.SOIL_MOISTURE
                || enabled() && MqttSoilMetric.forType(type).isPresent();
    }

    public void admission(long stream, long sensor, String topic) {
        requireReady();
        repository.admission(stream, sensor, topic);
    }

    public String basis(long stream) { return repository.streamBasis(stream); }
    public boolean expanded() { return repository.expanded(); }
}
