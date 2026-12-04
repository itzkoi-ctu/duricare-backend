package ctu.project.DuriCare.knowledge.importing.ai;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import ctu.project.DuriCare.knowledge.governance.ImportGovernanceAccess;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.*;
import java.util.function.Supplier;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AiWorkerDiagnosticsTest {
    AiStore store;AiReadiness ready;AiSuggestionService service;AiProvider provider;
    AiStore.Dispatch dispatch;Logger logger;ListAppender<ILoggingEvent> logs;
    @BeforeEach void setup() {
        store=mock(AiStore.class);ready=mock(AiReadiness.class);provider=mock(AiProvider.class);
        service=spy(new AiSuggestionService(mock(ImportGovernanceAccess.class),store,ready,new TransactionTemplate(mock(PlatformTransactionManager.class))));
        doAnswer(inv->((Supplier<?>)inv.getArgument(0)).get()).when(service).transaction(any());
        when(ready.healthy()).thenReturn(true);when(ready.enabled()).thenReturn(true);
        var job=new AiStore.Job(3,UUID.randomUUID(),UUID.randomUUID(),"RUNNING",1,null,null,null,null,1,null,null,null,null,null,null,null);
        dispatch=new AiStore.Dispatch(job,1,1,"PRIVATE_SOURCE_ENVELOPE",false);
        when(store.due()).thenReturn(List.of(Map.of("actor_id",3L,"operation_id",job.id())));
        when(store.claim(3,job.id())).thenReturn(dispatch);when(store.job(3,job.id(),false)).thenReturn(job);
        logger=(Logger)LoggerFactory.getLogger(AiWorker.class);logs=new ListAppender<>();logs.start();logger.addAppender(logs);
    }
    @AfterEach void cleanup(){logger.detachAppender(logs);logs.stop();}
    void tick(){try(var worker=new AiWorker(service,()->provider)){worker.tick();}}
    void assertPrivateLog(String reason) {
        assertEquals(1,logs.list.size());var event=logs.list.get(0);
        assertEquals("Knowledge import AI validation rejected operation="+dispatch.job().id()+" attempt=1 reason="+reason,event.getFormattedMessage());
        assertNull(event.getThrowableProxy());
        assertArrayEquals(new Object[]{dispatch.job().id(),1,AiFailure.Diagnostic.valueOf(reason)},event.getArgumentArray());
        assertFalse(event.getFormattedMessage().contains("PRIVATE"));assertFalse(event.getFormattedMessage().contains("SECRET"));
    }
    @Test void realOutputValidationCategorySurvivesWorkerAndNoExtraCallIsMade() {
        var reply=new AiProvider.Reply("OK","{PRIVATE_PROVIDER_BODY SECRET_TOKEN", "stop","PRIVATE_MODEL",7,9,0);
        when(provider.call(eq(dispatch.envelope()),eq(false),any())).thenReturn(reply);
        when(store.reconstruct(dispatch,reply)).thenAnswer(inv->AiOutput.validate(reply.content().getBytes(java.nio.charset.StandardCharsets.UTF_8),reply.finish(),AiOutputDiagnosticsTest.SOURCE,AiOutputDiagnosticsTest.SELECTED));
        tick();assertPrivateLog("JSON_INVALID");
        var settled=ArgumentCaptor.forClass(AiProvider.Reply.class);verify(store).finish(eq(dispatch),settled.capture(),isNull());
        assertEquals(new AiProvider.Reply("INVALID",null,null,"PRIVATE_MODEL",7,9,0),settled.getValue());
        verify(provider,times(1)).call(eq(dispatch.envelope()),eq(false),any());verify(ready,never()).failed();
    }
    @Test void sourceRecheckFailureIsNotMisreportedAsBadModelJson() {
        var reply=new AiProvider.Reply("OK","PRIVATE_PROVIDER_BODY","PRIVATE_FINISH","PRIVATE_MODEL",7,9,0);
        when(provider.call(anyString(),anyBoolean(),any())).thenReturn(reply);
        when(store.reconstruct(dispatch,reply)).thenThrow(new AiFailure(409,"PRIVATE_SOURCE_RECHECK SECRET_TOKEN"));
        tick();assertPrivateLog("SOURCE_RECHECK_REJECTED");
        verify(store).finish(eq(dispatch),argThat(r->r.disposition().equals("INVALID")&&r.content()==null&&r.finish()==null),isNull());
        verify(provider,times(1)).call(anyString(),anyBoolean(),any());verify(ready,never()).failed();
    }
    @Test void successfulValidationKeepsOriginalReplyAndResultWithoutRejectionLog() {
        var reply=new AiProvider.Reply("OK","TEST_VALID_BODY","stop","TEST_MODEL",7,9,0);
        var result=AiOutput.validate(AiOutputDiagnosticsTest.output(AiOutputDiagnosticsTest.item()),"stop",AiOutputDiagnosticsTest.SOURCE,AiOutputDiagnosticsTest.SELECTED);
        when(provider.call(anyString(),anyBoolean(),any())).thenReturn(reply);when(store.reconstruct(dispatch,reply)).thenReturn(result);
        tick();assertTrue(logs.list.isEmpty());verify(store).finish(dispatch,reply,result);verify(provider,times(1)).call(anyString(),anyBoolean(),any());
    }
}
