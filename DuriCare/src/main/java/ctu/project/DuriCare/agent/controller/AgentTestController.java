package ctu.project.DuriCare.agent.controller;

import ctu.project.DuriCare.agent.dto.AgentAskRequest;
import ctu.project.DuriCare.agent.dto.AgentAskResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ctu.project.DuriCare.agent.conversation.*;

import java.util.*;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@org.springframework.security.access.prepost.PreAuthorize("hasAnyRole('ADMIN', 'OWNER')")
@RequestMapping("/api/agent")
@RequiredArgsConstructor
@Slf4j
public class AgentTestController {
    private final IAgentConversationService conversations;

    @PostMapping("/ask")
    public AgentAskResponse ask(@jakarta.validation.Valid @RequestBody AgentAskRequest request) {
        return conversations.ask(request);
    }

    @org.springframework.web.bind.annotation.GetMapping("/conversations")
    public List<ConversationSummary> list() {
        return conversations.list();
    }

    @org.springframework.web.bind.annotation.GetMapping("/conversations/{id}/messages")
    public List<MessageResponse> messages(@org.springframework.web.bind.annotation.PathVariable UUID id) {
        return conversations.messages(id);
    }

    @org.springframework.web.bind.annotation.GetMapping("/conversations/{conversationId}/messages/{messageId}/citations/{citationId}/chunks/{chunkId}")
    public org.springframework.http.ResponseEntity<ctu.project.DuriCare.knowledge.governance.GovernedKnowledgeRepository.Passage> passage(
            @org.springframework.web.bind.annotation.PathVariable UUID conversationId,
            @org.springframework.web.bind.annotation.PathVariable Long messageId,
            @org.springframework.web.bind.annotation.PathVariable UUID citationId,
            @org.springframework.web.bind.annotation.PathVariable UUID chunkId) {
        return org.springframework.http.ResponseEntity.ok().header("Cache-Control","no-store")
                .body(conversations.passage(conversationId,messageId,citationId,chunkId));
    }

    @org.springframework.web.bind.annotation.DeleteMapping("/conversations/{id}")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void delete(@org.springframework.web.bind.annotation.PathVariable UUID id) {
        conversations.delete(id);
    }
}
