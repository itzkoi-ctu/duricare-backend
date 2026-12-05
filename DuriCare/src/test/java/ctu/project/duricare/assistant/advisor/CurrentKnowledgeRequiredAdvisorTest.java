package ctu.project.duricare.assistant.advisor;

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
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.ToolCallingAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.messages.AssistantMessage;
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

import ctu.project.duricare.assistant.config.AuthorizedToolCallback;
import ctu.project.duricare.assistant.conversation.service.ToolInvocationRecorder;
import ctu.project.duricare.assistant.service.AgentChatService;
import ctu.project.duricare.assistant.service.ChatRoundBudget;
import ctu.project.duricare.assistant.service.ChatScopeTestSupport;
import ctu.project.duricare.assistant.service.DeepSeekChatErrorHandler;
import ctu.project.duricare.assistant.service.GeminiQuotaGuard;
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
import static org.assertj.core.api.Assertions.filter;
import static org.assertj.core.api.Assertions.from;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.description;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.same;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Actual client/advisor/tool loop; no provider/network/DB. */
public class CurrentKnowledgeRequiredAdvisorTest {
    static final String BAD = "TEST_REJECTED_DRAFT\nCăn cứ: TEST history source (tầng B)";
    static final String GOOD = "TEST current answer\nCăn cứ: TEST current source (tầng A)";
    final ChatModel deepseek = mock(ChatModel.class), gemini = mock(ChatModel.class);
    final CurrentUserContext users = AuthTestSupport.adminContext();
    final Fixture tools = new Fixture();
    public static class Fixture {
        int searches, profiles, reads;
        boolean empty;
        public int searchCount() {
            return searches;
        }
        @Tool(description = "TEST registered source search")
        public List<KnowledgeHit> searchKnowledge(ToolContext c) {
            searches++;
            var h = empty
                    ? List.<KnowledgeHit>of()
                    : List.of(new KnowledgeHit("TEST-id", "TEST source", "TEST current source", KnowledgeEntry.Tier.A,
                            null, .9, 1, .93));
            ((CitationEvidence) c.getContext().get(CitationEvidence.CONTEXT_KEY)).record(h);
            return h;
        }
        @Tool(description = "TEST authorized profile fixture")
        public String getZoneProfile() {
            profiles++;
            return "TEST known stage";
        }
        @Tool(description = "TEST unrelated registered read")
        public String readTest() {
            reads++;
            return "TEST data";
        }
    }
    ChatResponse answer(String s) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(s))));
    }
    ChatResponse tool(String n) {
        return new ChatResponse(List.of(new Generation(AssistantMessage.builder().content("")
                .toolCalls(List.of(new AssistantMessage.ToolCall(UUID.randomUUID().toString(), "function", n, "{}")))
                .build())));
    }
    Map<String, Object> context(Prompt p) {
        return ((ToolCallingChatOptions) p.getOptions()).getToolContext();
    }
    List<String> names(Prompt p) {
        return ((ToolCallingChatOptions) p.getOptions()).getToolCallbacks().stream()
                .map(x -> x.getToolDefinition().name()).toList();
    }
    boolean required(Prompt p) {
        return p.getOptions() instanceof DeepSeekChatOptions d
                ? "required".equals(d.getToolChoice())
                : p.getOptions() instanceof GoogleGenAiChatOptions g && g.getToolChoice() != null
                        && g.getToolChoice().mode() == GoogleGenAiChatOptions.ToolChoice.Mode.ANY;
    }
    ChatClient client(ChatModel model, boolean omitSearch, GovernedRetrievalRuntime runtime,
            GovernedGateService gates) {
        var callbacks = Arrays.stream(ToolCallbacks.from(tools))
                .filter(t -> !omitSearch || !t.getToolDefinition().name().equals("searchKnowledge"))
                .map(t -> new AuthorizedToolCallback(t, users)).toArray(ToolCallback[]::new);
        var b = ChatClient.builder(model, ObservationRegistry.NOOP, null, null, ToolCallingAdvisor.builder())
                .defaultToolCallbacks(callbacks)
                .defaultAdvisors(new CurrentKnowledgeRequiredAdvisor(), new ChatRoundBudgetAdvisor());
        if (runtime != null) {
            b.defaultAdvisors(new GovernedDispatchAdvisor(runtime, gates));
        }
        return b.build();
    }
    AgentChatService service(String provider, boolean omitSearch, GovernedRetrievalRuntime runtime,
            GovernedGateService gates) {
        when(deepseek.getOptions()).thenReturn(DeepSeekChatOptions.builder().disableThinking().build());
        when(gemini.getOptions()).thenReturn(GoogleGenAiChatOptions.builder().build());
        return ChatScopeTestSupport
                .allow(new AgentChatService(client(new GeminiQuotaGuard(gemini, false), omitSearch, runtime, gates),
                        client(deepseek, omitSearch, runtime, gates), "TEST-gemini", "TEST-deepseek", users, gates,
                        runtime, provider));
    }

    @ParameterizedTest
    @ValueSource(strings = {"deepseek", "gemini"})
    void ignoredReminderNowCarriesRequiredChoiceAndActualSourceSearch(String provider) {
        var model = provider.equals("deepseek") ? deepseek : gemini;
        var prompts = new ArrayList<Prompt>();
        when(model.call(any(Prompt.class))).thenAnswer(i -> {
            Prompt p = i.getArgument(0);
            prompts.add(p);
            return required(p) ? tool("searchKnowledge") : tools.searches == 0 ? answer(BAD) : answer(GOOD);
        });
        var recorder = new ToolInvocationRecorder("TEST-required");
        var result = service(provider, false, null, null).ask("TEST annual or each dose?",
                List.of(new UserMessage("TEST fertilizer"), new AssistantMessage("TEST old guidance")),
                "Viewing TEST authorized zone", recorder);
        assertThat(result.value()).isEqualTo(GOOD);
        assertThat(tools.searches).isEqualTo(1);
        assertThat(prompts).hasSize(3);
        assertThat(required(prompts.get(0))).isFalse();
        assertThat(required(prompts.get(1))).isTrue();
        assertThat(required(prompts.get(2))).isFalse();
        assertThat(names(prompts.get(1))).containsExactlyInAnyOrder("searchKnowledge", "getZoneProfile");
        assertThat(names(prompts.get(0))).contains("readTest");
        assertThat(names(prompts.get(2))).contains("readTest");
        for (var p : prompts) {
            assertThat(context(p).get(ChatRoundBudget.CONTEXT_KEY))
                    .isSameAs(context(prompts.get(0)).get(ChatRoundBudget.CONTEXT_KEY));
            assertThat(context(p).get(CurrentUserContext.TOOL_CONTEXT_KEY)).isEqualTo(users.getCurrentUser());
        }
        assertThat(recorder.snapshot()).extracting(ToolInvocationRecorder.Invocation::name)
                .containsExactly("searchKnowledge");
        assertThat(prompts.get(1).getInstructions())
                .noneSatisfy(m -> assertThat(m.getText()).contains("TEST_REJECTED_DRAFT"));
        if (prompts.get(1).getOptions() instanceof GoogleGenAiChatOptions g) {
            assertThat(g.getToolChoice().allowedFunctionNames()).containsExactlyInAnyOrder("searchKnowledge",
                    "getZoneProfile");
        }
    }

    @Test
    void profileMayBeResolvedFirstThenOrdinaryToolsReturnAfterKnowledge() {
        var prompts = new ArrayList<Prompt>();
        when(deepseek.call(any(Prompt.class))).thenAnswer(i -> {
            prompts.add(i.getArgument(0));
            return switch (prompts.size()) {
                case 1 -> answer(BAD);
                case 2 -> tool("getZoneProfile");
                case 3 -> tool("searchKnowledge");
                case 4 -> tool("readTest");
                default -> answer(GOOD);
            };
        });
        assertThat(service("deepseek", false, null, null).ask("TEST fertilizer").value()).isEqualTo(GOOD);
        assertThat(required(prompts.get(1))).isTrue();
        assertThat(required(prompts.get(2))).isTrue();
        assertThat(required(prompts.get(3))).isFalse();
        assertThat(tools.profiles).isEqualTo(1);
        assertThat(tools.searches).isEqualTo(1);
        assertThat(tools.reads).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"deepseek", "gemini"})
    void recoveryQuotaFallbackKeepsRequiredSelectionOnOtherProvider(String provider) {
        var first = provider.equals("deepseek") ? deepseek : gemini;
        var second = provider.equals("deepseek") ? gemini : deepseek;
        var count = new AtomicInteger();
        var prompts = new ArrayList<Prompt>();
        when(first.call(any(Prompt.class))).thenAnswer(i -> {
            prompts.add(i.getArgument(0));
            if (count.incrementAndGet() == 1) {
                return answer(BAD);
            }
            if (provider.equals("deepseek")) {
                throw new DeepSeekChatErrorHandler.ChatQuotaExceeded();
            }
            throw new ApiException(429, "TEST", "TEST quota");
        });
        when(second.call(any(Prompt.class))).thenAnswer(i -> {
            Prompt p = i.getArgument(0);
            prompts.add(p);
            return required(p) ? tool("searchKnowledge") : answer(GOOD);
        });
        assertThat(service(provider, false, null, null).ask("TEST fertilizer").value()).isEqualTo(GOOD);
        assertThat(prompts).hasSize(4);
        assertThat(required(prompts.get(1))).isTrue();
        assertThat(required(prompts.get(2))).isTrue();
        assertThat(required(prompts.get(3))).isFalse();
        for (var p : prompts) {
            assertThat(context(p).get(ChatRoundBudget.CONTEXT_KEY))
                    .isSameAs(context(prompts.get(0)).get(ChatRoundBudget.CONTEXT_KEY));
        }
    }

    @Test
    void providerIgnoringRequiredChoiceIsStillRefused() {
        when(deepseek.call(any(Prompt.class))).thenReturn(answer(BAD));
        assertThat(service("deepseek", false, null, null).ask("TEST fertilizer").value())
                .isEqualTo(CitationEvidence.UNVERIFIED_CITATION);
        verify(deepseek, times(2)).call(any(Prompt.class));
        assertThat(tools.searches).isZero();
    }

    @Test
    void toolOutsideRequiredAllowlistNeverExecutes() {
        when(deepseek.call(any(Prompt.class))).thenReturn(answer(BAD), tool("readTest"));
        assertThat(service("deepseek", false, null, null).ask("TEST fertilizer").value())
                .isEqualTo(CitationEvidence.UNVERIFIED_CITATION);
        assertThat(tools.reads).isZero();
        verify(deepseek, times(2)).call(any(Prompt.class));
    }

    @Test
    void missingRegisteredSearchFailsBeforeRecoveryProviderCall() {
        when(deepseek.call(any(Prompt.class))).thenReturn(answer(BAD));
        assertThat(service("deepseek", true, null, null).ask("TEST fertilizer").value())
                .isEqualTo(CitationEvidence.UNVERIFIED_CITATION);
        verify(deepseek).call(any(Prompt.class));
    }

    @Test
    void repeatedProfileCallsRemainInsideEightDispatches() {
        var n = new AtomicInteger();
        when(deepseek.call(any(Prompt.class)))
                .thenAnswer(i -> n.incrementAndGet() == 1 ? answer(BAD) : tool("getZoneProfile"));
        var result = service("deepseek", false, null, null).ask("TEST fertilizer");
        assertThat(result.value()).isEqualTo(ChatRoundBudget.REFUSAL);
        verify(deepseek, times(8)).call(any(Prompt.class));
        assertThat(tools.searches).isZero();
    }

    @Test
    void emptyRequiredSearchRetainsNoKnowledgeGuard() {
        tools.empty = true;
        var n = new AtomicInteger();
        when(deepseek.call(any(Prompt.class))).thenAnswer(i -> switch (n.incrementAndGet()) {
            case 1 -> answer(BAD);
            case 2 -> tool("searchKnowledge");
            default -> answer(GOOD);
        });
        assertThat(service("deepseek", false, null, null).ask("TEST fertilizer").value())
                .isEqualTo(CitationEvidence.NO_KNOWLEDGE);
    }

    @Test
    void existingSearchAndUnrelatedAnswerDoNotForceTools() {
        var prompts = new ArrayList<Prompt>();
        when(deepseek.call(any(Prompt.class))).thenAnswer(i -> {
            prompts.add(i.getArgument(0));
            return prompts.size() == 1 ? tool("searchKnowledge") : answer(GOOD);
        });
        assertThat(service("deepseek", false, null, null).ask("TEST fertilizer").value()).isEqualTo(GOOD);
        assertThat(prompts).allSatisfy(p -> assertThat(required(p)).isFalse());
        reset(deepseek);
        when(deepseek.call(any(Prompt.class))).thenReturn(answer("TEST navigation"));
        assertThat(service("deepseek", false, null, null).ask("TEST navigation").value()).isEqualTo("TEST navigation");
        verify(deepseek).call(any(Prompt.class));
    }

    @Test
    void afterRequiredSearchPublicationAdmissionIsStillMandatory() {
        var runtime = mock(GovernedRetrievalRuntime.class);
        var gates = mock(GovernedGateService.class);
        when(runtime.enabled()).thenReturn(true);
        when(runtime.maxModelRounds()).thenReturn(8);
        when(gates.admitAnswer(any(), anyString())).thenThrow(new GovernedEvidence.Rejected());
        when(deepseek.call(any(Prompt.class))).thenReturn(answer(BAD), tool("searchKnowledge"), answer(GOOD));
        var result = service("deepseek", false, runtime, gates).ask("TEST fertilizer");
        assertThat(result.value()).isEqualTo(GovernedEvidence.REFUSAL);
        assertThat(result.evidence().rejected()).isTrue();
        verify(gates).admitAnswer(any(), eq(GOOD));
    }

    @Test
    void schedulerDoesNotAcquireRequiredChoiceFromRecoveryState() {
        var evidence = new CitationEvidence();
        evidence.requireCurrentRetrieval();
        var options = DeepSeekChatOptions.builder().disableThinking()
                .toolContext(Map.of(CitationEvidence.CONTEXT_KEY, evidence)).build();
        var request = new ChatClientRequest(new Prompt("TEST scheduler", options), Map.of("duricare.path", "assess"));
        var chain = mock(CallAdvisorChain.class);
        var expected = new ChatClientResponse(answer("TEST scheduler response"), Map.of());
        when(chain.nextCall(request)).thenReturn(expected);
        assertThat(new CurrentKnowledgeRequiredAdvisor().adviseCall(request, chain)).isSameAs(expected);
        verify(chain).nextCall(same(request));
    }

    @Test
    void thinkingEnabledIsRejectedRatherThanSilentlyOverridden() {
        var evidence = new CitationEvidence();
        evidence.requireCurrentRetrieval();
        var options = DeepSeekChatOptions.builder().enableThinking().toolCallbacks(ToolCallbacks.from(tools))
                .toolContext(Map.of(CitationEvidence.CONTEXT_KEY, evidence)).build();
        var request = new ChatClientRequest(new Prompt("TEST", options), Map.of("duricare.path", "ask"));
        var chain = mock(CallAdvisorChain.class);
        assertThatThrownBy(() -> new CurrentKnowledgeRequiredAdvisor().adviseCall(request, chain))
                .isInstanceOf(GovernedEvidence.Rejected.class);
        verifyNoInteractions(chain);
    }

    @Test
    void unknownProviderOptionsFailClosedBeforeDispatch() {
        var evidence = new CitationEvidence();
        evidence.requireCurrentRetrieval();
        var options = ToolCallingChatOptions.builder().toolCallbacks(ToolCallbacks.from(tools))
                .toolContext(Map.of(CitationEvidence.CONTEXT_KEY, evidence)).build();
        var request = new ChatClientRequest(new Prompt("TEST", options), Map.of("duricare.path", "ask"));
        var chain = mock(CallAdvisorChain.class);
        assertThatThrownBy(() -> new CurrentKnowledgeRequiredAdvisor().adviseCall(request, chain))
                .isInstanceOf(GovernedEvidence.Rejected.class);
        verifyNoInteractions(chain);
    }
}
