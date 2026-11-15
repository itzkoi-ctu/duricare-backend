package ctu.project.DuriCare.device.weather;

import ctu.project.DuriCare.agent.conversation.*;
import ctu.project.DuriCare.agent.service.AgentChatService;
import ctu.project.DuriCare.agent.dto.*;
import ctu.project.DuriCare.auth.*;
import ctu.project.DuriCare.device.repository.ZoneRepository;
import ctu.project.DuriCare.testing.IsolatedDatabaseTest;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.util.*;
import java.util.concurrent.atomic.*;
import java.util.function.Function;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Actual service orchestration and PG transactions; repository methods are fixture adapters. */
@IsolatedDatabaseTest
class WeatherConsumerIntegrationTest {
    WeatherEvidenceIntegrationTest h;AgentConversationService chatService;AgentChatService model;UUID conversation;AtomicReference<UUID> receipt;AtomicBoolean rejectLink;
    @SuppressWarnings("unchecked") <T> ObjectProvider<T> provider(T value){var p=(ObjectProvider<T>)mock(ObjectProvider.class);when(p.getIfAvailable()).thenReturn(value);return p;}
    @BeforeEach void setup()throws Exception{
        h=new WeatherEvidenceIntegrationTest();h.setup();var f=h.f;conversation=UUID.randomUUID();receipt=new AtomicReference<>();rejectLink=new AtomicBoolean();
        var conversations=mock(AgentConversationRepository.class);var messages=mock(AgentMessageRepository.class);var users=mock(UserRepository.class);var zones=mock(ZoneRepository.class);model=mock(AgentChatService.class);
        var user=new User();user.setId(101L);user.setEmail("owner@weather.invalid");user.setRole(Role.OWNER);when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        var c=new AgentConversation();c.setId(conversation);c.setUser(user);f.db.jdbc.update("INSERT INTO "+f.schema+".agent_conversation VALUES(?,101)",conversation);when(conversations.findOwnedForUpdate(conversation,101L)).thenReturn(Optional.of(c));
        when(messages.findByConversation_IdOrderByIdDesc(any(),any())).thenReturn(List.of());when(zones.findByFarm_IdOrderByCodeAsc(any())).thenReturn(List.of());
        when(messages.save(any())).thenAnswer(i->i.getArgument(0));
        when(messages.saveAndFlush(any())).thenAnswer(i->{AgentMessage m=i.getArgument(0);assertTrue(TransactionSynchronizationManager.isActualTransactionActive());m.setId(500L);f.db.jdbc.update("INSERT INTO "+f.schema+".agent_message VALUES(500,?,'ASSISTANT',NULL)",conversation);return m;});
        when(model.ask(anyString(),anyList(),anyString(),any())).thenAnswer(i->{
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive(),"No model input while preparation tx/connection is held");
            var saved=h.receipt();receipt.set(saved.receiptId());
            // Independent physical connection sees receipt before the fake model consumes it.
            try(var independent=f.runtime.getConnection();var s=independent.prepareStatement("SELECT count(*) FROM "+f.schema+".wx_evidence_receipt WHERE id=?")){s.setObject(1,saved.receiptId());try(var r=s.executeQuery()){assertTrue(r.next());assertEquals(1,r.getInt(1));}}
            ToolInvocationRecorder recorder=i.getArgument(3);recorder.record("getWeatherEvidence","{\"zoneCode\":\"TEST-WX\"}","{\"zoneCode\":\"TEST-WX\",\"receiptId\":\""+saved.receiptId()+"\",\"receiptSha256\":\""+saved.receiptSha256()+"\"}");return new AgentChatService.Result<>("TEST model-derived weather unavailable","TEST stub");
        });
        when(model.admit(any(),any())).thenAnswer(i->{Function<String,Object> persistence=i.getArgument(1);return persistence.apply(null);});
        IWeatherHistoryService weather=mock(IWeatherHistoryService.class);doAnswer(i->{h.harness.service.linkReceipt(i.getArgument(0),i.getArgument(1),i.getArgument(2));if(rejectLink.get())throw new IllegalStateException("TEST failure after use insert");return null;}).when(weather).linkReceipt(any(),any(),any());
        PlatformTransactionManager tx=new JdbcTransactionManager(f.runtime);
        chatService=new AgentConversationService(conversations,messages,users,h.harness.users,zones,model,new AgentMemory(6,12000),new AgentRateLimiter(10),new tools.jackson.databind.ObjectMapper(),new ctu.project.DuriCare.config.ApiHistoryLimits(30,20000,100,500),provider(tx),null);
        chatService.configureWeatherEvidence(new WeatherSettings(true,false,false,true),provider(weather));
    }
    @Test void actualChatCommitsReceiptBeforeModelThenAssistantAndUseTogether(){try(var scope=h.harness.owner()){var result=chatService.ask(new AgentAskRequest("TEST weather",conversation,null));assertEquals("TEST stub",result.modelUsed());assertEquals(1,h.f.db.jdbc.queryForObject("SELECT count(*) FROM "+h.f.schema+".agent_message",Integer.class));assertEquals(1,h.f.db.jdbc.queryForObject("SELECT count(*) FROM "+h.f.schema+".wx_evidence_use",Integer.class));}}
    @Test void linkFailureRollsBackActualChatAssistantAndUseButRetainsReceipt(){rejectLink.set(true);try(var scope=h.harness.owner()){assertThrows(IllegalStateException.class,()->chatService.ask(new AgentAskRequest("TEST weather",conversation,null)));assertEquals(0,h.f.db.jdbc.queryForObject("SELECT count(*) FROM "+h.f.schema+".agent_message",Integer.class));assertEquals(0,h.f.db.jdbc.queryForObject("SELECT count(*) FROM "+h.f.schema+".wx_evidence_use",Integer.class));assertNotNull(h.harness.service.receipt(h.harness.location.farmId(),receipt.get()));}}
    @Test void existingGateBRejectionPreventsWeatherLinkAndAssistantSave(){doThrow(new ctu.project.DuriCare.agent.knowledge.GovernedEvidence.Rejected()).when(model).admit(any(),any());try(var scope=h.harness.owner()){var result=chatService.ask(new AgentAskRequest("TEST weather",conversation,null));assertEquals(ctu.project.DuriCare.agent.knowledge.GovernedEvidence.REFUSAL,result.answer());assertEquals(0,h.f.db.jdbc.queryForObject("SELECT count(*) FROM "+h.f.schema+".agent_message",Integer.class));assertEquals(0,h.f.db.jdbc.queryForObject("SELECT count(*) FROM "+h.f.schema+".wx_evidence_use",Integer.class));}}
}
