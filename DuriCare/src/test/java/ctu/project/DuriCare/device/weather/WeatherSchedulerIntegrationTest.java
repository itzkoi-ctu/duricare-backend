package ctu.project.DuriCare.device.weather;

import ctu.project.DuriCare.agent.scheduler.AgenticAlertScheduler;
import ctu.project.DuriCare.agent.service.*;
import ctu.project.DuriCare.agent.dto.AgenticAssessment;
import ctu.project.DuriCare.device.entity.*;
import ctu.project.DuriCare.device.repository.*;
import ctu.project.DuriCare.notification.NotificationSender;
import ctu.project.DuriCare.testing.IsolatedDatabaseTest;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.util.*;
import java.util.concurrent.atomic.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@IsolatedDatabaseTest
class WeatherSchedulerIntegrationTest {
    WeatherEvidenceIntegrationTest h;AgenticAlertScheduler scheduler;NotificationSender notifications;AtomicBoolean fail;AtomicReference<UUID> receipt;
    AtomicBoolean additional=new AtomicBoolean(),withoutPreloaded=new AtomicBoolean(),incomplete=new AtomicBoolean();
    @SuppressWarnings("unchecked") <T> ObjectProvider<T> provider(T value){var p=(ObjectProvider<T>)mock(ObjectProvider.class);when(p.getIfAvailable()).thenReturn(value);return p;}
    @BeforeEach void setup()throws Exception{
        h=new WeatherEvidenceIntegrationTest();h.setup();var f=h.f;fail=new AtomicBoolean();receipt=new AtomicReference<>();var zones=mock(ZoneRepository.class);var alerts=mock(AlertRepository.class);var trees=mock(TreeRepository.class);var chat=mock(AgentChatService.class);var evidence=mock(AssessmentEvidenceService.class);notifications=mock(NotificationSender.class);
        var farm=Farm.builder().id(h.harness.location.farmId()).name("TEST scheduler farm").build();var zone=Zone.builder().id(1L).code("TEST-WX").name("TEST scheduler zone").farm(farm).build();when(zones.findByCode("TEST-WX")).thenReturn(Optional.of(zone));when(trees.findByZoneId(1L)).thenReturn(List.of());
        when(evidence.collect(anyString(),any())).thenAnswer(i->{assertFalse(TransactionSynchronizationManager.isActualTransactionActive());var saved=withoutPreloaded.get()?null:h.receipt();receipt.set(saved==null?null:saved.receiptId());return new AssessmentEvidenceService.Evidence(null,"TEST stored model-derived unavailable weather",List.of(),null,receipt.get());});
        when(chat.assess(anyString(),anyList())).thenAnswer(i->{assertFalse(TransactionSynchronizationManager.isActualTransactionActive());if(receipt.get()!=null)assertEquals(1,f.db.jdbc.queryForObject("SELECT count(*) FROM "+f.schema+".wx_evidence_receipt WHERE id=?",Integer.class,receipt.get()));var extra=additional.get()?List.of(h.receipt().receiptId()):List.<UUID>of();return new AgentChatService.Result<>(new AgenticAssessment(true,"WARNING","TEST fixture grounded explanation"),"TEST model stub",null,extra,incomplete.get());});
        when(alerts.saveAndFlush(any())).thenAnswer(i->{Alert a=i.getArgument(0);a.setId(900L);assertTrue(TransactionSynchronizationManager.isActualTransactionActive());f.db.jdbc.update("INSERT INTO "+f.schema+".alert VALUES(900,1,?,NULL)",a.getMessage());return a;});
        var weather=mock(IWeatherHistoryService.class);doAnswer(i->{h.harness.service.linkReceipt(i.getArgument(0),i.getArgument(1),i.getArgument(2));if(fail.get())throw new IllegalStateException("TEST link rollback");return null;}).when(weather).linkReceipt(any(),any(),any());
        scheduler=new AgenticAlertScheduler(zones,alerts,trees,chat,notifications,evidence,mock(AssessmentGroundingCheck.class),h.harness.users);
        PlatformTransactionManager tx=new JdbcTransactionManager(f.runtime);scheduler.configureWeatherEvidence(new WeatherSettings(true,false,false,true),provider(weather),provider(tx));
    }
    @Test void schedulerCommitsAlertAndReceiptUseBeforeNotification(){doAnswer(i->{assertFalse(TransactionSynchronizationManager.isActualTransactionActive());assertEquals(1,h.f.db.jdbc.queryForObject("SELECT count(*) FROM "+h.f.schema+".wx_evidence_use",Integer.class));return null;}).when(notifications).send(anyString());scheduler.evaluateZone("TEST-WX");assertEquals(1,h.f.db.jdbc.queryForObject("SELECT count(*) FROM "+h.f.schema+".alert",Integer.class));verify(notifications).send(anyString());}
    @Test void schedulerLinkFailureRollsBackAlertAndUseAndSendsNothing(){fail.set(true);assertThrows(IllegalStateException.class,()->scheduler.evaluateZone("TEST-WX"));assertEquals(0,h.f.db.jdbc.queryForObject("SELECT count(*) FROM "+h.f.schema+".alert",Integer.class));assertEquals(0,h.f.db.jdbc.queryForObject("SELECT count(*) FROM "+h.f.schema+".wx_evidence_use",Integer.class));assertEquals(1,h.f.db.jdbc.queryForObject("SELECT count(*) FROM "+h.f.schema+".wx_evidence_receipt",Integer.class));verifyNoInteractions(notifications);}
    @Test void additionalToolReceiptAndPreloadedReceiptBothJoinAlertSave(){additional.set(true);scheduler.evaluateZone("TEST-WX");assertEquals(2,h.f.db.jdbc.queryForObject("SELECT count(*) FROM "+h.f.schema+".wx_evidence_use WHERE target_id='900'",Integer.class));verify(notifications).send(anyString());}
    @Test void additionalOnlyWeatherReceiptStillRequiresAtomicSave(){additional.set(true);withoutPreloaded.set(true);scheduler.evaluateZone("TEST-WX");assertEquals(1,h.f.db.jdbc.queryForObject("SELECT count(*) FROM "+h.f.schema+".wx_evidence_use WHERE target_id='900'",Integer.class));verify(notifications).send(anyString());}
    @Test void incompleteAdditionalReceiptCaptureSuppressesSaveAndNotification(){incomplete.set(true);assertThrows(WeatherFailure.class,()->scheduler.evaluateZone("TEST-WX"));assertEquals(0,h.f.db.jdbc.queryForObject("SELECT count(*) FROM "+h.f.schema+".alert",Integer.class));assertEquals(0,h.f.db.jdbc.queryForObject("SELECT count(*) FROM "+h.f.schema+".wx_evidence_use",Integer.class));verifyNoInteractions(notifications);}
}
