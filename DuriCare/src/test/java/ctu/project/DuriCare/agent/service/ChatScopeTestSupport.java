package ctu.project.DuriCare.agent.service;

import static org.mockito.Mockito.*;

/** Explicitly isolate pre-existing routing/grounding tests from the new classifier.
 * Real scope, shared-budget, fallback and wire integration have separate tests.
 * Production constructors ALWAYS classify; this test-only spy skips no answer guard.
 */
public final class ChatScopeTestSupport {
    private ChatScopeTestSupport() { }
    public static AgentChatService allow(AgentChatService service) {
        var spy = spy(service);
        doReturn(new AgentChatService.Result<>(ChatQuestionScope.IN_SCOPE, "TEST-scope-stub"))
                .when(spy).classifyScope(anyList(), anyMap());
        return spy;
    }
}
