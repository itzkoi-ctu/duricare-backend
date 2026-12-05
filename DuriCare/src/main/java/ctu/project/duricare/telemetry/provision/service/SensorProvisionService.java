package ctu.project.duricare.telemetry.provision.service;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.mqtt.dto.MqttSoilMetric;
import ctu.project.duricare.telemetry.mqtt.exception.MqttSoilFailure;
import ctu.project.duricare.telemetry.mqtt.repository.MqttSoilRepository;
import ctu.project.duricare.telemetry.mqtt.service.MqttSoilPolicy;
import ctu.project.duricare.telemetry.provision.dto.SensorProvisionRequest;

@Service
@RequiredArgsConstructor
public class SensorProvisionService implements ISensorProvisionService {
    private static final Logger LOG = LoggerFactory.getLogger(SensorProvisionService.class);
    private final MqttSoilRepository repository;
    private final MqttSoilPolicy policy;
    private final CurrentUserContext users;
    private final PlatformTransactionManager transactions;

    @Override
    public Result provision(String zone, SensorType type, SensorProvisionRequest request) {
        var user = users.getCurrentUser();
        if (user.role() != Role.ADMIN || user.systemInvocation() || user.farmId() != null) {
            throw new ForbiddenException();
        }
        var metric = MqttSoilMetric.forType(type).orElseThrow(() -> MqttSoilFailure.invalid("sensorType"));
        if (!metric.unit().equals(request.unit())) {
            throw MqttSoilFailure.invalid("unit");
        }
        policy.requireReady();
        var tx = new TransactionTemplate(transactions);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        tx.setTimeout(5);
        try {
            return tx.execute(status -> create(zone, type, request));
        } catch (DataIntegrityViolationException concurrentLegacyCreator) {
            // Failed SQL transaction is discarded. A separate statement/transaction sees the committed winner.
            try {
                return tx.execute(status -> create(zone, type, request));
            } catch (DataAccessException | TransactionException unavailable) {
                throw new MqttSoilFailure(503, "MS_STORE_UNAVAILABLE");
            }
        } catch (DataAccessException | TransactionException unavailable) {
            throw new MqttSoilFailure(503, "MS_STORE_UNAVAILABLE");
        }
    }

    private Result create(String zone, SensorType type, SensorProvisionRequest request) {
        repository.limits();
        long actor = repository.actor(users.getCurrentUser().email());
        long zoneId = repository.zone(zone);
        var sensor = repository.ensure(zoneId, type, request.unit(), true);
        users.assertZoneAccess(sensor.zoneCode());
        repository.actor(users.getCurrentUser().email());
        if (sensor.created()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    LOG.info("MQTT soil Sensor created actorId={} sensorId={} zoneId={} type={} unit={} reason={}",
                            actor, sensor.id(), zoneId, type, sensor.unit(), request.reason());
                }
            });
        }
        return new Result(sensor.id(), sensor.zoneCode(), type, sensor.unit(), sensor.created());
    }
}
