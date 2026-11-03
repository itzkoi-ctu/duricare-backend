package ctu.project.DuriCare.knowledge.governance;

import ctu.project.DuriCare.agent.service.*;

import ctu.project.DuriCare.agent.knowledge.*;
import ctu.project.DuriCare.agent.config.*;
import ctu.project.DuriCare.agent.scheduler.AgenticAlertScheduler;
import ctu.project.DuriCare.agent.tool.SensorSnapshot;
import ctu.project.DuriCare.device.entity.*;
import ctu.project.DuriCare.device.repository.*;
import ctu.project.DuriCare.knowledge.governance.*;
import ctu.project.DuriCare.auth.CurrentUserContext;
import ctu.project.DuriCare.notification.NotificationSender;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.*;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.junit.jupiter.api.Test;
import java.util.*;
import java.util.function.Function;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReviewerGovernedCitationBudgetTest {
    @Test void validBoundedAssessmentMustStillCreateAlertAfterServerAddsExactCitation() {
        var zones=mock(ZoneRepository.class);var alerts=mock(AlertRepository.class);var trees=mock(TreeRepository.class);
        var evidenceService=mock(AssessmentEvidenceService.class);var grounding=mock(AssessmentGroundingCheck.class);var notifications=mock(NotificationSender.class);
        var users=new CurrentUserContext(zones);
        var zone=Zone.builder().id(2L).code("TEST-REVIEW-ZONE").farm(Farm.builder().id(1L).build()).build();
        when(zones.findAll()).thenReturn(List.of(zone));
        when(alerts.findByZoneIdAndResolvedFalse(2L)).thenReturn(List.of());
        when(trees.findByZoneId(2L)).thenReturn(List.of());
        var ref=new KnowledgeProvenance("GOVERNED",UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),1,UUID.randomUUID(),"TEST section 1","a".repeat(64),"b".repeat(64),"DURI-1B-v1");
        var hit=new KnowledgeHit(ref.hitId(),"TEST content","TEST source",KnowledgeEntry.Tier.A,null,.9,1,.93,ref);
        when(evidenceService.collect(anyString(),any())).thenReturn(new AssessmentEvidenceService.Evidence(new SensorSnapshot(30.0,80.0,66.0,zone.getCode()),"TEST verified fixture",List.of(hit)));
        // Render the production citation implementation, using only a synthetic authoritative PG row.
        var repo=mock(PublicationRepository.class);var jdbc=mock(JdbcTemplate.class);
        when(repo.jdbc()).thenReturn(jdbc);when(repo.table(anyString())).thenAnswer(i->"test_fixture."+i.getArgument(0));
        var config=mock(PublicationConfig.class);var fp=new PublicationDtos.Fingerprint(1,"TEST","TEST-fixed",3,"COSINE","gov");when(config.fingerprint()).thenReturn(fp);
        var manifest=Map.of("sourceTitle","TEST source","assessedTier","A");
        var projection=Map.of("projectionVersion",1,"embeddingModelId","TEST","embeddingModelRevision","TEST-fixed","dimension",3,"distance","COSINE","collection","gov");
        var row=new HashMap<String,Object>();row.put("id",ref.publicationId());row.put("fingerprint",PublicationCanonical.JSON.writeValueAsString(projection));row.put("manifest",PublicationCanonical.JSON.writeValueAsString(manifest));
        when(jdbc.queryForList(anyString(),any(UUID.class))).thenReturn(List.of(row));
        var authority=new GovernedKnowledgeRepository(repo,mock(PublicationSchema.class),config);
        String citation=authority.citations(List.of(ref));
        assertThat(citation).contains(ref.publicationId().toString(),ref.chunkId().toString());
        var gates=mock(GovernedGateService.class);when(gates.acceptSelected(anyList())).thenAnswer(i->i.getArgument(0));
        when(gates.admitAnswer(any(),anyString())).thenAnswer(i->i.getArgument(1)+citation);
        when(gates.admit(any(),any())).thenAnswer(i->{Function<String,?> callback=i.getArgument(1);return callback.apply("{\"schemaVersion\":1}");});
        var runtime=mock(GovernedRetrievalRuntime.class);when(runtime.enabled()).thenReturn(true);when(runtime.maxModelRounds()).thenReturn(8);
        var model=mock(ChatModel.class);when(model.getOptions()).thenReturn(GoogleGenAiChatOptions.builder().build());
        String explanation="TEST-valid ".repeat(80);assertThat(explanation.length()).isLessThan(900);
        String answer=PublicationCanonical.JSON.writeValueAsString(Map.of("needsAlert",true,"severity","WARNING","explanation",explanation));
        when(model.call(any(Prompt.class))).thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(answer))),ChatResponseMetadata.builder().model("TEST-model").build()));
        var client=ChatClient.builder(model).defaultAdvisors(new GovernedDispatchAdvisor(runtime,gates)).build();
        var chat=new AgentChatService(client,client,"TEST-model","TEST-fallback",users,gates,runtime);
        var scheduler=new AgenticAlertScheduler(zones,alerts,trees,chat,notifications,evidenceService,grounding,users);
        System.out.println("REVIEW modelExplanationLength="+explanation.length()+" citationLength="+citation.length()+" total="+(explanation.length()+citation.length()));
        scheduler.evaluateZones();
        var saved=org.mockito.ArgumentCaptor.forClass(Alert.class);
        verify(alerts).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getMessage().length()).isLessThanOrEqualTo(1000);
        verify(notifications).send(anyString());
    }
}
