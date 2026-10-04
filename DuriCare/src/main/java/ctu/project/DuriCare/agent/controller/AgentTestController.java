package ctu.project.DuriCare.agent.controller;

import ctu.project.DuriCare.agent.dto.AgentAskRequest;
import ctu.project.DuriCare.agent.dto.AgentAskResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ctu.project.DuriCare.agent.service.AgentChatService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@org.springframework.security.access.prepost.PreAuthorize("isAuthenticated()")
@RequestMapping("/api/agent")
@RequiredArgsConstructor
@Slf4j
public class AgentTestController {
    private final AgentChatService agentChatService;

    @PostMapping("/ask")
    public AgentAskResponse ask(@RequestBody AgentAskRequest request) {
        var result = agentChatService.ask(request.question());
        return new AgentAskResponse(result.value(), result.modelUsed());
    }
}
