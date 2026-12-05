package ctu.project.duricare.weather;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import ctu.project.duricare.alerting.entity.Alert;
import ctu.project.duricare.alerting.repository.AlertRepository;
import ctu.project.duricare.alerting.service.AgenticAlertEvaluationService;
import ctu.project.duricare.alerting.service.AssessmentEvidenceService;
import ctu.project.duricare.alerting.service.AssessmentGroundingCheck;
import ctu.project.duricare.assistant.dto.AgenticAssessment;
import ctu.project.duricare.assistant.service.AgentChatService;
import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.repository.TreeRepository;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.notification.service.NotificationSender;
import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.weather.config.WeatherSettings;
import ctu.project.duricare.weather.exception.WeatherFailure;
import ctu.project.duricare.weather.service.IWeatherHistoryService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyList;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@IsolatedDatabaseTest
class WeatherSchedulerIntegrationTest {
    WeatherEvidenceIntegrationTest h;
    AgenticAlertEvaluationService scheduler;
    NotificationSender notifications;
    AtomicBoolean fail;
    AtomicReference<UUID> receipt;
    AtomicBoolean additional = new AtomicBoolean(), withoutPreloaded = new AtomicBoolean(),
            incomplete = new AtomicBoolean();
    @SuppressWarnings("unchecked")
    <T> ObjectProvider<T> provider(T value) {
        var p = (ObjectProvider<T>) mock(ObjectProvider.class);
        when(p.getIfAvailable()).thenReturn(value);
        return p;
    }
    @BeforeEach
    void setup() throws Exception {
        h = new WeatherEvidenceIntegrationTest();
        h.setup();
        var f = h.f;
        fail = new AtomicBoolean();
        receipt = new AtomicReference<>();
        var zones = mock(ZoneRepository.class);
        var alerts = mock(AlertRepository.class);
        var trees = mock(TreeRepository.class);
        var chat = mock(AgentChatService.class);
        var evidence = mock(AssessmentEvidenceService.class);
        notifications = mock(NotificationSender.class);
        var farm = Farm.builder().id(h.harness.location.farmId()).name("TEST scheduler farm").build();
        var zone = Zone.builder().id(1L).code("TEST-WX").name("TEST scheduler zone").farm(farm).build();
        when(zones.findByCode("TEST-WX")).thenReturn(Optional.of(zone));
        when(trees.findByZoneId(1L)).thenReturn(List.of());
        when(evidence.collect(anyString(), any())).thenAnswer(i -> {
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
            var saved = withoutPreloaded.get() ? null : h.receipt();
            receipt.set(saved == null ? null : saved.receiptId());
            return new AssessmentEvidenceService.Evidence(null, "TEST stored model-derived unavailable weather",
                    List.of(), null, receipt.get());
        });
        when(chat.assess(anyString(), anyList())).thenAnswer(i -> {
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
            if (receipt.get() != null) {
                assertEquals(1,
                        f.db.jdbc.queryForObject("SELECT count(*) FROM " + f.schema + ".wx_evidence_receipt WHERE id=?",
                                Integer.class, receipt.get()));
            }
            var extra = additional.get() ? List.of(h.receipt().receiptId()) : List.<UUID>of();
            return new AgentChatService.Result<>(
                    new AgenticAssessment(true, "WARNING", "TEST fixture grounded explanation"), "TEST model stub",
                    null, extra, incomplete.get());
        });
        when(alerts.saveAndFlush(any())).thenAnswer(i -> {
            Alert a = i.getArgument(0);
            a.setId(900L);
            assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
            f.db.jdbc.update("INSERT INTO " + f.schema + ".alert VALUES(900,1,?,NULL)", a.getMessage());
            return a;
        });
        var weather = mock(IWeatherHistoryService.class);
        doAnswer(i -> {
            h.harness.service.linkReceipt(i.getArgument(0), i.getArgument(1), i.getArgument(2));
            if (fail.get()) {
                throw new IllegalStateException("TEST link rollback");
            }
            return null;
        }).when(weather).linkReceipt(any(), any(), any());
        scheduler = new AgenticAlertEvaluationService(zones, alerts, trees, chat, notifications, evidence,
                mock(AssessmentGroundingCheck.class), h.harness.users);
        PlatformTransactionManager tx = new JdbcTransactionManager(f.runtime);
        scheduler.configureWeatherEvidence(new WeatherSettings(true, false, false, true), provider(weather),
                provider(tx));
    }
    @Test
    void schedulerCommitsAlertAndReceiptUseBeforeNotification() {
        doAnswer(i -> {
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
            assertEquals(1, h.f.db.jdbc.queryForObject("SELECT count(*) FROM " + h.f.schema + ".wx_evidence_use",
                    Integer.class));
            return null;
        }).when(notifications).send(anyString());
        scheduler.evaluateZone("TEST-WX");
        assertEquals(1, h.f.db.jdbc.queryForObject("SELECT count(*) FROM " + h.f.schema + ".alert", Integer.class));
        verify(notifications).send(anyString());
    }
    @Test
    void schedulerLinkFailureRollsBackAlertAndUseAndSendsNothing() {
        fail.set(true);
        assertThrows(IllegalStateException.class, () -> scheduler.evaluateZone("TEST-WX"));
        assertEquals(0, h.f.db.jdbc.queryForObject("SELECT count(*) FROM " + h.f.schema + ".alert", Integer.class));
        assertEquals(0,
                h.f.db.jdbc.queryForObject("SELECT count(*) FROM " + h.f.schema + ".wx_evidence_use", Integer.class));
        assertEquals(1, h.f.db.jdbc.queryForObject("SELECT count(*) FROM " + h.f.schema + ".wx_evidence_receipt",
                Integer.class));
        verifyNoInteractions(notifications);
    }
    @Test
    void additionalToolReceiptAndPreloadedReceiptBothJoinAlertSave() {
        additional.set(true);
        scheduler.evaluateZone("TEST-WX");
        assertEquals(2, h.f.db.jdbc.queryForObject(
                "SELECT count(*) FROM " + h.f.schema + ".wx_evidence_use WHERE target_id='900'", Integer.class));
        verify(notifications).send(anyString());
    }
    @Test
    void additionalOnlyWeatherReceiptStillRequiresAtomicSave() {
        additional.set(true);
        withoutPreloaded.set(true);
        scheduler.evaluateZone("TEST-WX");
        assertEquals(1, h.f.db.jdbc.queryForObject(
                "SELECT count(*) FROM " + h.f.schema + ".wx_evidence_use WHERE target_id='900'", Integer.class));
        verify(notifications).send(anyString());
    }
    @Test
    void incompleteAdditionalReceiptCaptureSuppressesSaveAndNotification() {
        incomplete.set(true);
        assertThrows(WeatherFailure.class, () -> scheduler.evaluateZone("TEST-WX"));
        assertEquals(0, h.f.db.jdbc.queryForObject("SELECT count(*) FROM " + h.f.schema + ".alert", Integer.class));
        assertEquals(0,
                h.f.db.jdbc.queryForObject("SELECT count(*) FROM " + h.f.schema + ".wx_evidence_use", Integer.class));
        verifyNoInteractions(notifications);
    }
}
