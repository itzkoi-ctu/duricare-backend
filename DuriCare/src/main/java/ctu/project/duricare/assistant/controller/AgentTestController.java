package ctu.project.duricare.assistant.controller;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import ctu.project.duricare.assistant.conversation.dto.ConversationSummary;
import ctu.project.duricare.assistant.conversation.dto.MessageResponse;
import ctu.project.duricare.assistant.conversation.service.IAgentConversationService;
import ctu.project.duricare.assistant.dto.AgentAskRequest;
import ctu.project.duricare.assistant.dto.AgentAskResponse;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedPassage;

@RestController
@PreAuthorize("hasAnyRole('ADMIN', 'OWNER')")
@RequestMapping("/api/agent")
@RequiredArgsConstructor
@Slf4j
public class AgentTestController {
    private final IAgentConversationService conversations;

    @PostMapping("/ask")
    public AgentAskResponse ask(@Valid @RequestBody AgentAskRequest request) {
        return conversations.ask(request);
    }

    @GetMapping("/conversations")
    public List<ConversationSummary> list() {
        return conversations.list();
    }

    @GetMapping("/conversations/{id}/messages")
    public List<MessageResponse> messages(@PathVariable UUID id) {
        return conversations.messages(id);
    }

    @GetMapping("/conversations/{conversationId}/messages/{messageId}/citations/{citationId}/chunks/{chunkId}")
    public ResponseEntity<GovernedPassage> passage(@PathVariable UUID conversationId, @PathVariable Long messageId,
            @PathVariable UUID citationId, @PathVariable UUID chunkId) {
        return ResponseEntity.ok().header("Cache-Control", "no-store")
                .body(conversations.passage(conversationId, messageId, citationId, chunkId));
    }

    @DeleteMapping("/conversations/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        conversations.delete(id);
    }
}
