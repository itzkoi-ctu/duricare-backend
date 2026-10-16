package ctu.project.DuriCare.agent.scheduler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.List;
import java.time.Instant;
import java.time.Duration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ResponseEntity;
import org.springframework.ai.chat.model.ChatResponse;
import ctu.project.DuriCare.agent.service.AgentChatService;
import ctu.project.DuriCare.agent.service.AssessmentEvidenceService;
import ctu.project.DuriCare.agent.service.AssessmentGroundingCheck;
import ctu.project.DuriCare.agent.tool.SensorSnapshot;

import ctu.project.DuriCare.agent.dto.AgenticAssessment;
import ctu.project.DuriCare.device.entity.Alert;
import ctu.project.DuriCare.device.entity.Tree;
import ctu.project.DuriCare.device.entity.Zone;
import ctu.project.DuriCare.device.enums.AlertSource;
import ctu.project.DuriCare.device.enums.GrowthStage;
import ctu.project.DuriCare.device.repository.AlertRepository;
import ctu.project.DuriCare.device.repository.TreeRepository;
import ctu.project.DuriCare.device.repository.ZoneRepository;
import ctu.project.DuriCare.notification.NotificationSender;

class AgenticAlertSchedulerTest {
    private final ZoneRepository zones = mock(ZoneRepository.class);
    private final AlertRepository alerts = mock(AlertRepository.class);
    private final TreeRepository trees = mock(TreeRepository.class);
    private final ChatClient client = mock(ChatClient.class);
    private final ChatClient.ChatClientRequestSpec request = mock(ChatClient.ChatClientRequestSpec.class);
    private final ChatClient.CallResponseSpec response = mock(ChatClient.CallResponseSpec.class);
    private final AssessmentEvidenceService evidenceService = mock(AssessmentEvidenceService.class);
    private final AssessmentGroundingCheck groundingCheck = mock(AssessmentGroundingCheck.class);
    private final NotificationSender sender = mock(NotificationSender.class);
    private final ctu.project.DuriCare.auth.CurrentUserContext users = new ctu.project.DuriCare.auth.CurrentUserContext(zones);
    private final AgentChatService service = new AgentChatService(client, mock(ChatClient.class), "gemini-test", "deepseek-flash", users);
    private final AgenticAlertScheduler scheduler = new AgenticAlertScheduler(zones, alerts, trees, service, sender, evidenceService, groundingCheck, users);
    private final Zone zone = Zone.builder().id(2L).code("ZONE-02").build();

    @BeforeEach
    void setup() {
        zone.setFarm(ctu.project.DuriCare.device.entity.Farm.builder().id(1L).build());
        when(request.toolContext(anyMap())).thenReturn(request);
        when(evidenceService.collect(anyString(), any())).thenReturn(new AssessmentEvidenceService.Evidence(
                new SensorSnapshot(30.7, 64.5, 100.0, zone.getCode()), "verified context",
                List.of(new ctu.project.DuriCare.agent.knowledge.KnowledgeHit("test", "verified context", null,
                        ctu.project.DuriCare.agent.knowledge.KnowledgeEntry.Tier.UNKNOWN, null, .8, .5, .71))));
        when(request.advisors(any(java.util.function.Consumer.class))).thenReturn(request);
        when(zones.findAll()).thenReturn(List.of(zone));
        when(alerts.findByZoneIdAndResolvedFalse(2L)).thenReturn(List.of());
        Tree tree = new Tree();
        tree.setGrowthStage(GrowthStage.RA_HOA);
        when(trees.findByZoneId(2L)).thenReturn(List.of(tree));
        when(client.prompt()).thenReturn(request);
        when(request.user(anyString())).thenReturn(request);
        when(request.call()).thenReturn(response);
        when(response.responseEntity(AgenticAssessment.class)).thenAnswer(invocation ->
                new ResponseEntity<>(new ChatResponse(List.of()), response.entity(AgenticAssessment.class)));
    }

    @Test
    void savesNotifiesAndDeduplicatesNextRunWhileHardAlertsDoNotSkipAssessment() {
        List<Alert> stored = new ArrayList<>();
        Alert hard = new Alert();
        hard.setSource(AlertSource.HARD);
        stored.add(hard);
        when(alerts.findByZoneIdAndResolvedFalse(2L)).thenAnswer(invocation -> List.copyOf(stored));
        when(alerts.save(any(Alert.class))).thenAnswer(invocation -> {
            Alert alert = invocation.getArgument(0);
            stored.add(alert);
            return alert;
        });
        when(response.entity(AgenticAssessment.class))
                .thenReturn(new AgenticAssessment(true, "WARNING", "Combined evidence requires attention"));

        scheduler.evaluateZones();
        scheduler.evaluateZones();

        verify(client, times(1)).prompt();
        var saved = ArgumentCaptor.forClass(Alert.class);
        verify(alerts).save(saved.capture());
        Alert alert = saved.getValue();
        assertThat(alert.getZone()).isSameAs(zone);
        assertThat(alert.getSource()).isEqualTo(AlertSource.AGENTIC);
        assertThat(alert.getType()).isEqualTo("AGENTIC_ASSESSMENT");
        assertThat(alert.getSeverity()).isEqualTo("WARNING");
        assertThat(alert.getMessage()).isEqualTo("[modelUsed=gemini/gemini-test] Combined evidence requires attention");
        assertThat(alert.getCreatedAt()).isNotNull();
        assertThat(alert.isResolved()).isFalse();
        verify(sender).send("[ZONE-02] Combined evidence requires attention");
        verify(request).user(contains("RA_HOA"));
        verify(request).user(contains("VERIFIED TOOL OUTPUTS:"));
        var order = inOrder(evidenceService, client, groundingCheck, alerts);
        order.verify(evidenceService).collect("ZONE-02", GrowthStage.RA_HOA);
        order.verify(client).prompt();
        order.verify(groundingCheck).check(any(), eq("Combined evidence requires attention"), eq("gemini/gemini-test"));
        order.verify(alerts).save(any(Alert.class));
    }

    @Test
    void preemptiveAlertPreservesJavaComputedNumbersAndConfiguredHorizon() {
        Instant now = Instant.parse("2026-10-07T00:00:00Z");
        var hourlyFixture = new ctu.project.DuriCare.device.analytics.MoistureTrendProperties();
        hourlyFixture.setExpectedIntervalMinutes(60);
        var analyzer = new ctu.project.DuriCare.device.analytics.MoistureTrendAnalyzer(
                hourlyFixture, java.time.Clock.fixed(now, java.time.ZoneOffset.UTC));
        var readings = new ArrayList<ctu.project.DuriCare.device.analytics.MoistureTrendAnalyzer.Reading>();
        for (int h = -48; h <= 0; h++)
            readings.add(new ctu.project.DuriCare.device.analytics.MoistureTrendAnalyzer.Reading(now.plusSeconds(h * 3600L), 66.0 - h * .5));
        var trend = analyzer.analyze(readings, 60.0, 80.0, GrowthStage.PHAT_TRIEN_TRAI, null);
        when(evidenceService.collect(anyString(), any())).thenReturn(new AssessmentEvidenceService.Evidence(
                new SensorSnapshot(30.0, 80.0, 66.0, zone.getCode()), "verified context",
                List.of(new ctu.project.DuriCare.agent.knowledge.KnowledgeHit("test", "verified threshold", null,
                        ctu.project.DuriCare.agent.knowledge.KnowledgeEntry.Tier.UNKNOWN, null, .8, .5, .71)), trend));
        when(response.entity(AgenticAssessment.class)).thenReturn(new AgenticAssessment(true, "WARNING", "Cần theo dõi độ ẩm."));
        scheduler.evaluateZones();
        var saved = ArgumentCaptor.forClass(Alert.class);
        verify(alerts).save(saved.capture());
        assertThat(saved.getValue().getMessage()).contains("-0.500", "12.000", "60.0%", "2026-10-07T12:00:00Z", "HIGH");
        verify(sender).send(contains("12.000"));
        verify(request).user(contains("A pre-emptive WARNING may be warranted"));
        clearInvocations(request, alerts);
        org.springframework.test.util.ReflectionTestUtils.setField(scheduler, "horizonHours", 6.0);
        scheduler.evaluateZones();
        verify(request).user(contains("Do not invent a pre-emptive crossing forecast"));
        verify(alerts).save(saved.capture());
        assertThat(saved.getValue().getMessage()).doesNotContain("12.000");
    }

    @Test
    void fallbackAlertKeepsModelMetadataWithinDatabaseLimit() {
        var fallbackService = mock(AgentChatService.class);
        when(fallbackService.assess(anyString(), anyList())).thenReturn(new AgentChatService.Result<>(
                new AgenticAssessment(true, "WARNING", "x".repeat(1000)), "deepseek/deepseek-flash"));
        new AgenticAlertScheduler(zones, alerts, trees, fallbackService, sender, evidenceService, groundingCheck, users).evaluateZones();
        var saved = ArgumentCaptor.forClass(Alert.class);
        verify(alerts).save(saved.capture());
        assertThat(saved.getValue().getMessage()).startsWith("[modelUsed=deepseek/deepseek-flash] ")
                .hasSize(1000);
    }

    @Test
    void falseOutcomeDoesNotSaveOrNotify() {
        when(response.entity(AgenticAssessment.class)).thenReturn(new AgenticAssessment(false, null, "No new issue"));
        scheduler.evaluateZones();
        verify(alerts, never()).save(any());
        verifyNoInteractions(sender);
    }

    @Test
    void invalidStructuredAssessmentsDoNotCreateAlerts() {
        when(response.entity(AgenticAssessment.class)).thenReturn(null,
                new AgenticAssessment(true, "INFO", "Invalid severity"),
                new AgenticAssessment(true, "WARNING", " "),
                new AgenticAssessment(true, "CRITICAL", "x".repeat(1001)));
        for (int i = 0; i < 4; i++) scheduler.evaluateZones();
        verify(alerts, never()).save(any());
        verifyNoInteractions(sender);
    }

    @Test
    void oneZoneLlmFailureDoesNotStopNextZone() {
        Zone second = Zone.builder().id(3L).code("ZONE-03").farm(ctu.project.DuriCare.device.entity.Farm.builder().id(2L).build()).build();
        when(zones.findAll()).thenReturn(List.of(zone, second));
        when(response.entity(AgenticAssessment.class)).thenThrow(new IllegalStateException("Malformed JSON"))
                .thenReturn(new AgenticAssessment(true, "CRITICAL", "Second zone needs attention"));
        scheduler.evaluateZones();
        verify(sender).send("[ZONE-03] Second zone needs attention");
        verify(client, times(2)).prompt();
    }

    @Test
    void alertCreatedDuringLlmCallPreventsAnotherSave() {
        Alert existing = new Alert();
        existing.setSource(AlertSource.AGENTIC);
        existing.setCreatedAt(Instant.now());
        when(alerts.findByZoneIdAndResolvedFalse(2L)).thenReturn(List.of(), List.of(existing));
        when(response.entity(AgenticAssessment.class)).thenReturn(new AgenticAssessment(true, "WARNING", "Issue"));
        scheduler.evaluateZones();
        verify(alerts, never()).save(any());
        verifyNoInteractions(sender);
    }

    @Test
    void staleAgenticIsResolvedAndFreshAssessmentRuns() {
        Alert stale = new Alert();
        stale.setSource(AlertSource.AGENTIC);
        stale.setCreatedAt(Instant.now().minus(Duration.ofDays(21)));
        when(alerts.findByZoneIdAndResolvedFalse(2L)).thenReturn(List.of(stale));
        when(response.entity(AgenticAssessment.class)).thenReturn(new AgenticAssessment(true, "WARNING", "Fresh issue"));
        scheduler.evaluateZones();
        assertThat(stale.isResolved()).isTrue();
        verify(alerts).saveAll(List.of(stale));
        verify(client).prompt();
        verify(alerts).save(argThat(alert -> alert.getCreatedAt().isAfter(Instant.now().minusSeconds(10))));
    }

    @Test
    void configuredMaxAgeResolvesOldRowsButFreshAgenticStillSuppressesCall() {
        org.springframework.test.util.ReflectionTestUtils.setField(scheduler, "maxAgeHours", 2L);
        Alert stale = new Alert();
        stale.setSource(AlertSource.AGENTIC);
        stale.setCreatedAt(Instant.now().minus(Duration.ofHours(3)));
        Alert fresh = new Alert();
        fresh.setSource(AlertSource.AGENTIC);
        fresh.setCreatedAt(Instant.now().minus(Duration.ofMinutes(5)));
        when(alerts.findByZoneIdAndResolvedFalse(2L)).thenReturn(List.of(stale, fresh));
        scheduler.evaluateZones();
        assertThat(stale.isResolved()).isTrue();
        assertThat(fresh.isResolved()).isFalse();
        verify(alerts).saveAll(List.of(stale));
        verifyNoInteractions(client);
    }

    @Test
    void databaseSaveFailureDoesNotSendNotification() {
        when(response.entity(AgenticAssessment.class)).thenReturn(new AgenticAssessment(true, "WARNING", "Issue"));
        when(alerts.save(any())).thenThrow(new IllegalStateException("Save failed"));
        scheduler.evaluateZones();
        verifyNoInteractions(sender);
    }
}
