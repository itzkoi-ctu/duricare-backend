package ctu.project.duricare.assistant.service;

import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import com.google.genai.errors.ApiException;
import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.ToolCallingAdvisor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.deepseek.DeepSeekChatOptions;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.annotation.Tool;

import ctu.project.duricare.assistant.advisor.ChatRoundBudgetAdvisor;
import ctu.project.duricare.assistant.advisor.GovernedDispatchAdvisor;
import ctu.project.duricare.assistant.config.AuthorizedToolCallback;
import ctu.project.duricare.assistant.conversation.service.ToolInvocationRecorder;
import ctu.project.duricare.identity.AuthTestSupport;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.knowledge.retrieval.config.GovernedRetrievalRuntime;
import ctu.project.duricare.knowledge.retrieval.dto.CitationEvidence;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeHit;
import ctu.project.duricare.knowledge.retrieval.service.GovernedGateService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.from;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.description;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.startsWith;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Real ChatClient/advisor/tool loop; scripted models, no external HTTP/DB/LLM. */
class CurrentKnowledgeRecoveryTest {
    static final String SOURCE = "TEST current publication";
    static final String BAD = "UNVERIFIED_DRAFT_80_PERCENT\nCăn cứ: TEST old publication (tầng B)";
    static final String GOOD = "TEST grounded guidance\nCăn cứ: " + SOURCE + " (tầng A)";
    final ChatModel deepseek = mock(ChatModel.class), gemini = mock(ChatModel.class);
    final CurrentUserContext users = AuthTestSupport.adminContext();
    final Fixture tools = new Fixture();

    public static class Fixture {
        boolean empty;
        int searches;
        final List<Map<String, Object>> contexts = new ArrayList<>();
        @Tool(name = "searchKnowledge", description = "TEST source retrieval fixture")
        public List<KnowledgeHit> searchKnowledge(ToolContext context) {
            searches++;
            contexts.add(context.getContext());
            var hits = empty
                    ? List.<KnowledgeHit>of()
                    : List.of(new KnowledgeHit("TEST-row", "TEST source text", SOURCE, KnowledgeEntry.Tier.A, null, .9,
                            1, .92));
            ((CitationEvidence) context.getContext().get(CitationEvidence.CONTEXT_KEY)).record(hits);
            return hits;
        }
        @Tool(description = "TEST bounded non-knowledge tool")
        public String readTest() {
            return "TEST fixture";
        }
    }
    ChatResponse answer(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }
    ChatResponse callTool(String name) {
        return new ChatResponse(List.of(new Generation(AssistantMessage.builder().content("")
                .toolCalls(List.of(new AssistantMessage.ToolCall(UUID.randomUUID().toString(), "function", name, "{}")))
                .build())));
    }
    ChatClient client(ChatModel model, GovernedRetrievalRuntime runtime, GovernedGateService gates) {
        var callbacks = Arrays.stream(ToolCallbacks.from(tools)).map(t -> new AuthorizedToolCallback(t, users))
                .toArray(ToolCallback[]::new);
        var b = ChatClient.builder(model, ObservationRegistry.NOOP, null, null, ToolCallingAdvisor.builder())
                .defaultToolCallbacks(callbacks).defaultAdvisors(new ChatRoundBudgetAdvisor());
        if (runtime != null) {
            b.defaultAdvisors(new GovernedDispatchAdvisor(runtime, gates));
        }
        return b.build();
    }
    AgentChatService service(String primary, GovernedRetrievalRuntime runtime, GovernedGateService gates) {
        when(gemini.getOptions()).thenReturn(GoogleGenAiChatOptions.builder().build());
        when(deepseek.getOptions()).thenReturn(DeepSeekChatOptions.builder().build());
        return ChatScopeTestSupport.allow(new AgentChatService(
                client(new GeminiQuotaGuard(gemini, false), runtime, gates), client(deepseek, runtime, gates),
                "TEST-gemini", "TEST-deepseek", users, gates, runtime, primary));
    }
    Map<String, Object> context(Prompt p) {
        return ((ToolCallingChatOptions) p.getOptions()).getToolContext();
    }

    @ParameterizedTest
    @ValueSource(strings = {"deepseek", "gemini"})
    void firstQuestionRecoversThroughRegisteredToolWithSameTrustedContext(String primary) {
        var model = primary.equals("deepseek") ? deepseek : gemini;
        var prompts = new ArrayList<Prompt>();
        when(model.call(any(Prompt.class))).thenAnswer(i -> {
            prompts.add(i.getArgument(0));
            return prompts.size() == 1 ? answer(BAD) : prompts.size() == 2 ? callTool("searchKnowledge") : answer(GOOD);
        });
        var recorder = new ToolInvocationRecorder("TEST-recovery");
        var result = service(primary, null, null).ask("TEST fertilizer question", List.of(), "Viewing TEST-zone",
                recorder);
        assertThat(result.value()).isEqualTo(GOOD);
        assertThat(result.modelUsed()).isEqualTo(primary + "/TEST-" + primary);
        assertThat(tools.searches).isEqualTo(1);
        assertThat(recorder.snapshot()).extracting(ToolInvocationRecorder.Invocation::name)
                .containsExactly("searchKnowledge");
        assertThat(recorder.snapshot().get(0).outcome()).isEqualTo(ToolInvocationRecorder.Outcome.OK);
        for (var p : prompts) {
            assertThat(context(p).get(CurrentUserContext.TOOL_CONTEXT_KEY)).isEqualTo(users.getCurrentUser());
            assertThat(context(p).get(ChatRoundBudget.CONTEXT_KEY))
                    .isSameAs(context(prompts.get(0)).get(ChatRoundBudget.CONTEXT_KEY));
            assertThat(context(p).get(CitationEvidence.CONTEXT_KEY))
                    .isSameAs(context(prompts.get(0)).get(CitationEvidence.CONTEXT_KEY));
        }
        assertThat(prompts.get(1).getInstructions()).filteredOn(m -> m.getMessageType() == MessageType.SYSTEM)
                .allSatisfy(m -> assertThat(m.getText()).contains("CURRENT-REQUEST EVIDENCE RECOVERY",
                        "Viewing TEST-zone"));
        assertThat(prompts.get(1).getInstructions())
                .noneSatisfy(m -> assertThat(m.getText()).contains("UNVERIFIED_DRAFT_80_PERCENT"));
        verify(primary.equals("deepseek") ? gemini : deepseek, never()).call(any(Prompt.class));
    }

    @Test
    void followUpKeepsHistoryButRequiresNewKnowledgeRatherThanTrustingOldCitation() {
        var prompts = new ArrayList<Prompt>();
        when(deepseek.call(any(Prompt.class))).thenAnswer(i -> {
            prompts.add(i.getArgument(0));
            return prompts.size() == 1 ? answer(BAD) : prompts.size() == 2 ? callTool("searchKnowledge") : answer(GOOD);
        });
        List<Message> history = List.of(new UserMessage("TEST annual fertilizer?"),
                new AssistantMessage("TEST past answer\nCăn cứ: TEST old publication (tầng B)"));
        assertThat(service("deepseek", null, null)
                .ask("TEST each year or each dose?", history, "TEST authorized context", null).value()).isEqualTo(GOOD);
        for (int n = 0; n < 2; n++) {
            assertThat(prompts.get(n).getInstructions()).filteredOn(m -> m.getMessageType() != MessageType.SYSTEM)
                    .extracting(Message::getText).containsExactly(history.get(0).getText(), history.get(1).getText(),
                            "TEST each year or each dose?");
        }
        assertThat(tools.searches).isEqualTo(1);
    }

    @Test
    void successfulCurrentRetrievalDoesNotAddRecovery() {
        when(deepseek.call(any(Prompt.class))).thenReturn(callTool("searchKnowledge"), answer(GOOD));
        assertThat(service("deepseek", null, null).ask("TEST fertilizer").value()).isEqualTo(GOOD);
        verify(deepseek, times(2)).call(any(Prompt.class));
    }

    @Test
    void nextQuestionCannotBorrowPreviousRequestsCollectorOrBudget() {
        when(deepseek.call(any(Prompt.class))).thenReturn(callTool("searchKnowledge"), answer(GOOD), answer(BAD),
                callTool("searchKnowledge"), answer(GOOD));
        var svc = service("deepseek", null, null);
        assertThat(svc.ask("TEST first question").value()).isEqualTo(GOOD);
        assertThat(svc.ask("TEST follow-up question").value()).isEqualTo(GOOD);
        assertThat(tools.searches).isEqualTo(2);
        for (String key : List.of(CitationEvidence.CONTEXT_KEY, ChatRoundBudget.CONTEXT_KEY)) {
            assertThat(tools.contexts.get(1).get(key)).isNotSameAs(tools.contexts.get(0).get(key));
        }
        verify(deepseek, times(5)).call(any(Prompt.class));
    }

    @Test
    void badPairAfterCurrentRetrievalIsNotGivenAnExtraModelAttempt() {
        when(deepseek.call(any(Prompt.class))).thenReturn(callTool("searchKnowledge"), answer(BAD));
        assertThat(service("deepseek", null, null).ask("TEST fertilizer").value())
                .isEqualTo(CitationEvidence.UNVERIFIED_CITATION);
        verify(deepseek, times(2)).call(any(Prompt.class));
    }

    @Test
    void secondOmissionFailsClosedEvenWhenModelRemovesTheCitation() {
        when(deepseek.call(any(Prompt.class))).thenReturn(answer(BAD), answer("TEST unsupported 80% without source"));
        assertThat(service("deepseek", null, null).ask("TEST fertilizer").value())
                .isEqualTo(CitationEvidence.UNVERIFIED_CITATION);
        assertThat(tools.searches).isZero();
        verify(deepseek, times(2)).call(any(Prompt.class));
    }

    @Test
    void repeatedUnsupportedCitationGetsOnlyOneRecovery() {
        when(deepseek.call(any(Prompt.class))).thenReturn(answer(BAD));
        assertThat(service("deepseek", null, null).ask("TEST fertilizer").value())
                .isEqualTo(CitationEvidence.UNVERIFIED_CITATION);
        verify(deepseek, times(2)).call(any(Prompt.class));
    }

    @Test
    void emptyRecoveredSearchReturnsInsufficientEvidenceRatherThanInventedGuidance() {
        tools.empty = true;
        when(deepseek.call(any(Prompt.class))).thenReturn(answer(BAD), callTool("searchKnowledge"), answer(GOOD));
        var result = service("deepseek", null, null).ask("TEST fertilizer");
        assertThat(result.value()).isEqualTo(CitationEvidence.NO_KNOWLEDGE).doesNotContain("80%");
        assertThat(tools.searches).isEqualTo(1);
        verify(deepseek, times(3)).call(any(Prompt.class));
    }

    @Test
    void recoveryDoesNotRelaxNameTierMatching() {
        when(deepseek.call(any(Prompt.class))).thenReturn(answer(BAD), callTool("searchKnowledge"),
                answer("TEST advice\nCăn cứ: " + SOURCE + " (tầng B)"));
        assertThat(service("deepseek", null, null).ask("TEST fertilizer").value())
                .isEqualTo(CitationEvidence.UNVERIFIED_CITATION);
        verify(deepseek, times(3)).call(any(Prompt.class));
    }

    @Test
    void unrelatedReplyWithoutAttributionDoesNotTriggerKnowledgeOrExtraDispatch() {
        when(deepseek.call(any(Prompt.class))).thenReturn(answer("TEST navigation help"));
        assertThat(service("deepseek", null, null).ask("TEST open history").value()).isEqualTo("TEST navigation help");
        assertThat(tools.searches).isZero();
        verify(deepseek).call(any(Prompt.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"deepseek", "gemini"})
    void quotaDuringRecoveryKeepsSameBudgetAcrossFallback(String primary) {
        var first = primary.equals("deepseek") ? deepseek : gemini;
        var second = primary.equals("deepseek") ? gemini : deepseek;
        var n = new AtomicInteger();
        var prompts = new ArrayList<Prompt>();
        when(first.call(any(Prompt.class))).thenAnswer(i -> {
            prompts.add(i.getArgument(0));
            if (n.incrementAndGet() == 1) {
                return answer(BAD);
            }
            if (primary.equals("deepseek")) {
                throw new DeepSeekChatErrorHandler.ChatQuotaExceeded();
            }
            throw new ApiException(429, "TEST", "TEST quota");
        });
        when(second.call(any(Prompt.class))).thenAnswer(i -> {
            prompts.add(i.getArgument(0));
            return prompts.size() == 3 ? callTool("searchKnowledge") : answer(GOOD);
        });
        var result = service(primary, null, null).ask("TEST fertilizer");
        assertThat(result.value()).isEqualTo(GOOD);
        assertThat(result.modelUsed()).startsWith(primary.equals("deepseek") ? "gemini/" : "deepseek/");
        assertThat(prompts.get(1).getInstructions()).isEqualTo(prompts.get(2).getInstructions());
        for (var p : prompts) {
            assertThat(context(p).get(ChatRoundBudget.CONTEXT_KEY))
                    .isSameAs(context(prompts.get(0)).get(ChatRoundBudget.CONTEXT_KEY));
        }
        verify(first, times(2)).call(any(Prompt.class));
        verify(second, times(2)).call(any(Prompt.class));
    }

    @Test
    void recoveryCannotCreateNinthModelDispatch() {
        var n = new AtomicInteger();
        when(deepseek.call(any(Prompt.class))).thenAnswer(i -> {
            int round = n.incrementAndGet();
            return round < 7 ? callTool("readTest") : round == 7 ? answer(BAD) : callTool("searchKnowledge");
        });
        var result = service("deepseek", null, null).ask("TEST bounded fertilizer");
        assertThat(result.value()).isEqualTo(ChatRoundBudget.REFUSAL);
        assertThat(result.modelUsed()).isEqualTo("chat-guard");
        verify(deepseek, times(8)).call(any(Prompt.class));
    }

    @Test
    void lowerGovernedBudgetCannotBeResetByRecovery() {
        var runtime = mock(GovernedRetrievalRuntime.class);
        var gates = mock(GovernedGateService.class);
        when(runtime.enabled()).thenReturn(true);
        when(runtime.maxModelRounds()).thenReturn(1);
        when(deepseek.call(any(Prompt.class))).thenReturn(answer(BAD));
        var result = service("deepseek", runtime, gates).ask("TEST fertilizer");
        assertThat(result.value()).isEqualTo(GovernedEvidence.REFUSAL);
        assertThat(result.evidence().rejected()).isTrue();
        verify(deepseek).call(any(Prompt.class));
        verify(gates, never()).admitAnswer(any(), anyString());
    }

    @Test
    void failedRecoveryDiscardsGovernedEvidenceWithoutAdmission() {
        var runtime = mock(GovernedRetrievalRuntime.class);
        var gates = mock(GovernedGateService.class);
        when(runtime.enabled()).thenReturn(true);
        when(runtime.maxModelRounds()).thenReturn(8);
        when(deepseek.call(any(Prompt.class))).thenReturn(answer(BAD));
        var result = service("deepseek", runtime, gates).ask("TEST fertilizer");
        assertThat(result.value()).isEqualTo(GovernedEvidence.REFUSAL);
        assertThat(result.evidence().rejected()).isTrue();
        verify(deepseek, times(2)).call(any(Prompt.class));
        verify(gates, never()).admitAnswer(any(), anyString());
    }

    @Test
    void recoveredAnswerStillRequiresGovernedAdmission() {
        var runtime = mock(GovernedRetrievalRuntime.class);
        var gates = mock(GovernedGateService.class);
        when(runtime.enabled()).thenReturn(true);
        when(runtime.maxModelRounds()).thenReturn(8);
        when(gates.admitAnswer(any(), anyString())).thenThrow(new GovernedEvidence.Rejected());
        when(deepseek.call(any(Prompt.class))).thenReturn(answer(BAD), callTool("searchKnowledge"), answer(GOOD));
        var result = service("deepseek", runtime, gates).ask("TEST fertilizer");
        assertThat(result.value()).isEqualTo(GovernedEvidence.REFUSAL);
        assertThat(result.evidence().rejected()).isTrue();
        verify(gates).admitAnswer(any(), eq(GOOD));
    }

    @Test
    void recoveryTransportFailurePropagatesWithoutAnotherAttemptOrFallback() {
        var failure = new IllegalStateException("TEST timeout", new SocketTimeoutException());
        when(deepseek.call(any(Prompt.class))).thenReturn(answer(BAD)).thenThrow(failure);
        assertThatThrownBy(() -> service("deepseek", null, null).ask("TEST fertilizer")).isSameAs(failure);
        verify(deepseek, times(2)).call(any(Prompt.class));
        verify(gemini, never()).call(any(Prompt.class));
    }
}
