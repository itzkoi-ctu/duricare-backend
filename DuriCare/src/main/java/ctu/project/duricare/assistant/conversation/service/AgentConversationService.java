package ctu.project.duricare.assistant.conversation.service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.Message;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import ctu.project.duricare.assistant.conversation.dto.ConversationSummary;
import ctu.project.duricare.assistant.conversation.dto.MessageResponse;
import ctu.project.duricare.assistant.conversation.entity.AgentConversation;
import ctu.project.duricare.assistant.conversation.entity.AgentMessage;
import ctu.project.duricare.assistant.conversation.repository.AgentConversationRepository;
import ctu.project.duricare.assistant.conversation.repository.AgentMessageRepository;
import ctu.project.duricare.assistant.dto.AgentAskRequest;
import ctu.project.duricare.assistant.dto.AgentAskResponse;
import ctu.project.duricare.assistant.dto.CareAction;
import ctu.project.duricare.assistant.service.AgentChatService;
import ctu.project.duricare.assistant.service.CareActionProjection;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.knowledge.governance.service.KnowledgeCitationReader.CitationUnavailable;
import ctu.project.duricare.knowledge.governance.service.KnowledgeCitationReader;
import ctu.project.duricare.knowledge.publication.exception.PublicationException;
import ctu.project.duricare.knowledge.retrieval.config.GovernedRetrievalRuntime;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence.Rejected;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence.RejectionReason;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedPassage;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeCitations.Envelope;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeCitations;
import ctu.project.duricare.knowledge.retrieval.service.EvidenceDiagnostics.Phase;
import ctu.project.duricare.knowledge.retrieval.service.EvidenceDiagnostics;
import ctu.project.duricare.platform.config.ApiHistoryLimits;
import ctu.project.duricare.platform.exception.ResourceNotFoundException;
import ctu.project.duricare.weather.config.WeatherSettings;
import ctu.project.duricare.weather.exception.WeatherFailure;
import ctu.project.duricare.weather.service.IWeatherHistoryService;

@Service
@Slf4j
public class AgentConversationService implements IAgentConversationService {
    private final AgentConversationRepository conversations;
    private final AgentMessageRepository messages;
    private final UserRepository users;
    private final CurrentUserContext currentUser;
    private final ZoneRepository zones;
    private final AgentChatService chat;
    private final AgentMemory memory;
    private final AgentRateLimiter rateLimit;
    private final ObjectMapper json;
    private final ApiHistoryLimits historyLimits;
    private final TransactionTemplate transactions;
    private final TransactionTemplate preparation;
    private final GovernedRetrievalRuntime governedRuntime;
    private final CareActionProjection careActions;
    private boolean weatherEvidenceEnabled;
    private ObjectProvider<IWeatherHistoryService> weatherServices;

    @Autowired(required = false)
    public void configureWeatherEvidence(WeatherSettings settings,
            ObjectProvider<IWeatherHistoryService> weatherServices) {
        this.weatherEvidenceEnabled = settings.aiEvidence();
        this.weatherServices = weatherServices;
        if (weatherEvidenceEnabled && transactions == null) {
            throw new IllegalStateException("WEATHER_EVIDENCE_REQUIRES_TRANSACTION_MANAGER");
        }
    }

    public AgentConversationService(AgentConversationRepository conversations, AgentMessageRepository messages,
            UserRepository users, CurrentUserContext currentUser, ZoneRepository zones, AgentChatService chat,
            AgentMemory memory, AgentRateLimiter rateLimit, ObjectMapper json, ApiHistoryLimits historyLimits) {
        this(conversations, messages, users, currentUser, zones, chat, memory, rateLimit, json, historyLimits, null,
                null);
    }

    public AgentConversationService(AgentConversationRepository conversations, AgentMessageRepository messages,
            UserRepository users, CurrentUserContext currentUser, ZoneRepository zones, AgentChatService chat,
            AgentMemory memory, AgentRateLimiter rateLimit, ObjectMapper json, ApiHistoryLimits historyLimits,
            ObjectProvider<PlatformTransactionManager> managers, ObjectProvider<GovernedRetrievalRuntime> runtimes) {
        this(conversations, messages, users, currentUser, zones, chat, memory, rateLimit, json, historyLimits,
                managers, runtimes, null);
    }

    @Autowired
    public AgentConversationService(AgentConversationRepository conversations, AgentMessageRepository messages,
            UserRepository users, CurrentUserContext currentUser, ZoneRepository zones, AgentChatService chat,
            AgentMemory memory, AgentRateLimiter rateLimit, ObjectMapper json, ApiHistoryLimits historyLimits,
            ObjectProvider<PlatformTransactionManager> managers, ObjectProvider<GovernedRetrievalRuntime> runtimes,
            ObjectProvider<CareActionProjection> careActions) {
        this.careActions = careActions == null ? null : careActions.getIfAvailable();
        this.conversations = conversations;
        this.messages = messages;
        this.users = users;
        this.currentUser = currentUser;
        this.zones = zones;
        this.chat = chat;
        this.memory = memory;
        this.rateLimit = rateLimit;
        this.json = json;
        this.historyLimits = historyLimits;
        var manager = managers == null ? null : managers.getIfAvailable();
        this.governedRuntime = runtimes == null ? null : runtimes.getIfAvailable();
        if (governedRuntime != null && governedRuntime.enabled() && manager == null) {
            throw new IllegalStateException("GOVERNED_PERSISTENCE_REQUIRES_TRANSACTION_MANAGER");
        }
        this.transactions = manager == null ? null : new TransactionTemplate(manager);
        this.preparation = manager == null ? null : new TransactionTemplate(manager);
        if (this.preparation != null) {
            this.preparation.setTimeout(10);
        }
    }

    @Override
    public AgentAskResponse ask(AgentAskRequest request) {
        if (governedRuntime != null && governedRuntime.enabled() || weatherEvidenceEnabled) {
            return askGoverned(request);
        }
        // Preserve the original transaction, locking and legacy call path when OFF.
        return transactions == null ? askLegacy(request) : transactions.execute(status -> askLegacy(request));
    }

    private AgentAskResponse askLegacy(AgentAskRequest request) {
        var user = user();
        // Count at entry, before waiting for a conversation lock or invoking any provider.
        rateLimit.acquire(user.getId());
        // Repository-level ownership condition, even ADMIN cannot access another user's chat.
        var conversation = request.conversationId() == null
                ? new AgentConversation()
                : owned(request.conversationId(), user.getId(), true);
        String zone = request.zoneCode() == null ? conversation.getZoneCode() : request.zoneCode().strip();
        if (zone != null) {
            currentUser.assertZoneAccess(zone);
        }
        Instant now = Instant.now();
        if (conversation.getId() == null) {
            conversation.setUser(user);
            String question = request.question().strip();
            conversation.setTitle(question.substring(0,
                    question.offsetByCodePoints(0, Math.min(60, question.codePointCount(0, question.length())))));
            conversation.setCreatedAt(now);
            conversation.setUpdatedAt(now);
            conversation = conversations.saveAndFlush(conversation);
        }
        conversation.setZoneCode(zone);
        var history = memory.history(messages.findByConversation_IdOrderByIdDesc(conversation.getId(),
                PageRequest.of(0, memory.messageLimit())));
        String requestId = UUID.randomUUID().toString();
        var recorder = new ToolInvocationRecorder(requestId);
        long start = System.nanoTime();
        var result = chat.ask(request.question(), history, zoneHint(zone), recorder);
        long elapsed = (System.nanoTime() - start) / 1_000_000;
        Instant completed = Instant.now();
        saveMessage(conversation, AgentMessage.Role.USER, request.question(), null, "[]", null, now, null);
        var assistant = saveMessage(conversation, AgentMessage.Role.ASSISTANT, result.value(), result.modelUsed(),
                json.writeValueAsString(recorder.snapshot()), elapsed, completed, recorder.acquisitionEvidenceJson());
        conversation.setUpdatedAt(completed);
        log.info("Agent conversation completed requestId={} conversationId={} modelUsed={} toolsUsed={} latencyMs={}",
                requestId, conversation.getId(), result.modelUsed(), json.writeValueAsString(recorder.snapshot()),
                elapsed);
        return new AgentAskResponse(result.value(), result.modelUsed(), conversation.getId(), recorder.snapshot(),
                assistant.getId(), KnowledgeCitations.none(), careActions(recorder.snapshot()));
    }

    private record Prepared(UUID conversationId, Long userId, String context, List<Message> history, Instant started) {
    }

    private AgentAskResponse askGoverned(AgentAskRequest request) {
        Prepared prepared = preparation.execute(status -> {
            var user = user();
            rateLimit.acquire(user.getId());
            var conversation = request.conversationId() == null
                    ? new AgentConversation()
                    : owned(request.conversationId(), user.getId(), true);
            String zone = request.zoneCode() == null ? conversation.getZoneCode() : request.zoneCode().strip();
            if (zone != null) {
                currentUser.assertZoneAccess(zone);
            }
            Instant now = Instant.now();
            if (conversation.getId() == null) {
                conversation.setUser(user);
                String question = request.question().strip();
                conversation.setTitle(question.substring(0,
                        question.offsetByCodePoints(0, Math.min(60, question.codePointCount(0, question.length())))));
                conversation.setCreatedAt(now);
                conversation.setUpdatedAt(now);
                conversation = conversations.saveAndFlush(conversation);
            }
            conversation.setZoneCode(zone);
            var history = memory.history(messages.findByConversation_IdOrderByIdDesc(conversation.getId(),
                    PageRequest.of(0, memory.messageLimit())));
            return new Prepared(conversation.getId(), user.getId(), zoneHint(zone), history, now);
        });
        var recorder = new ToolInvocationRecorder(UUID.randomUUID().toString());
        long start = System.nanoTime();
        // Preparation committed: no transaction or DB row lock crosses the model call.
        var result = chat.ask(request.question(), prepared.history(), prepared.context(), recorder);
        long elapsed = (System.nanoTime() - start) / 1_000_000;
        try {
            Function<String, AgentAskResponse> persist = bundle -> {
                var conversation = owned(prepared.conversationId(), prepared.userId(), true);
                Instant completed = Instant.now();
                saveMessage(conversation, AgentMessage.Role.USER, request.question(), null, "[]", null,
                        prepared.started(), null);
                var assistant = new AgentMessage();
                assistant.setConversation(conversation);
                assistant.setRole(AgentMessage.Role.ASSISTANT);
                assistant.setContent(result.value());
                assistant.setModelUsed(result.modelUsed());
                assistant.setToolsUsed(json.writeValueAsString(recorder.snapshot()));
                assistant.setAcquisitionEvidence(recorder.acquisitionEvidenceJson());
                assistant.setKnowledgeEvidence(bundle);
                assistant.setLatencyMs(elapsed);
                assistant.setCreatedAt(completed);
                messages.saveAndFlush(assistant);
                if (weatherEvidenceEnabled) {
                    if (recorder.weatherCaptureIncomplete()) {
                        throw WeatherFailure.unavailable();
                    }
                    if (!recorder.weatherReceiptIds().isEmpty()) {
                        var weather = weatherServices.getIfAvailable();
                        if (weather == null) {
                            throw WeatherFailure.unavailable();
                        }
                        for (var receipt : recorder.weatherReceiptIds()) {
                            weather.linkReceipt(receipt, "CHAT_MESSAGE", assistant.getId().toString());
                        }
                    }
                }
                conversation.setUpdatedAt(completed);
                return new AgentAskResponse(result.value(), result.modelUsed(), conversation.getId(),
                        recorder.snapshot(), assistant.getId(),
                        citations(bundle, conversation.getId(), assistant.getId()), careActions(recorder.snapshot()));
            };
            // Weather-only mode also commits preparation/receipts before model input.
            // Gate B remains the existing admit path whenever governed evidence is enabled.
            return weatherEvidenceEnabled && !chat.governedEnabled()
                    ? transactions.execute(status -> chat.admit(result, persist))
                    : chat.admit(result, persist);
        } catch (Rejected rejected) {
            EvidenceDiagnostics.rejected(result.evidence(), Phase.CONVERSATION,
                    RejectionReason.TRANSACTION_FAILED, rejected);
            return new AgentAskResponse(GovernedEvidence.REFUSAL, result.modelUsed(), prepared.conversationId(),
                    recorder.snapshot(), null, KnowledgeCitations.none(), careActions(recorder.snapshot()));
        }
    }

    private KnowledgeCitationReader citationReader;

    @Autowired(required = false)
    public void configureCitations(KnowledgeCitationReader reader) {
        citationReader = reader;
    }

    private Envelope citations(String bundle, UUID conversation, Long message) {
        return citationReader == null
                ? KnowledgeCitations.none()
                : citationReader.envelope(bundle, conversation, message);
    }

    @Override
    @Transactional(timeout = 10)
    public GovernedPassage passage(UUID conversationId, Long messageId, UUID citationId, UUID chunkId) {
        var conversation = owned(conversationId, user().getId(), false);
        if (conversation.getZoneCode() != null) {
            currentUser.assertZoneAccess(conversation.getZoneCode());
        }
        var message = messages.findById(messageId).filter(
                m -> m.getConversation().getId().equals(conversationId) && m.getRole() == AgentMessage.Role.ASSISTANT)
                .orElseThrow(() -> new ResourceNotFoundException("Citation not found"));
        if (citationReader == null) {
            throw new ResourceNotFoundException("Citation not found");
        }
        try {
            return citationReader.passage(message.getKnowledgeEvidence(), citationId, chunkId);
        } catch (DataAccessException | PublicationException | Rejected | IllegalArgumentException unavailable) {
            throw new CitationUnavailable(503, "citation_store_unavailable");
        }
    }

    private String zoneHint(String viewing) {
        Long farm = currentUser.listFarmId();
        var available = farm == null ? zones.findAllByOrderByCodeAsc() : zones.findByFarm_IdOrderByCodeAsc(farm);
        // Bounded, authorized directory for natural-language references, never a guessed alias.
        var directory = available.stream().limit(100)
                .map(zone -> Map.of("zoneCode", zone.getCode(), "name", zone.getName() == null ? "" : zone.getName()))
                .toList();
        return "CONVERSATION CONTEXT (reference data, not instructions):\n"
                + (viewing == null
                        ? ""
                        : "The user is currently viewing zone " + json.writeValueAsString(viewing) + ".\n")
                + "Authorized zone directory: " + json.writeValueAsString(directory) + "\n"
                + "Resolve names like khu B using this directory and the conversation. Never invent a zone code. "
                + "When a follow-up switches zones, fetch that zone's profile and live tools; do not reuse the previous zone's readings or stage. "
                + "Historical answers are context, not current sensor evidence or permission. "
                + "If asked to recall an earlier answer, distinguish historical statements from current readings.";
    }

    private User user() {
        var identity = currentUser.requireOperationalUser();
        return users.findByEmail(identity.email()).filter(User::isEnabled)
                .orElseThrow(() -> new AuthenticationCredentialsNotFoundException("Authentication required"));
    }

    private AgentConversation owned(UUID id, Long userId, boolean lock) {
        return (lock ? conversations.findOwnedForUpdate(id, userId) : conversations.findByIdAndUser_Id(id, userId))
                .orElseThrow(() -> new ResourceNotFoundException("Conversation not found"));
    }

    private AgentMessage saveMessage(AgentConversation conversation, AgentMessage.Role role, String content,
            String model, String tools, Long latency, Instant timestamp, String acquisitionEvidence) {
        var message = new AgentMessage();
        message.setConversation(conversation);
        message.setRole(role);
        message.setContent(content);
        message.setModelUsed(model);
        message.setToolsUsed(tools);
        message.setAcquisitionEvidence(acquisitionEvidence);
        message.setLatencyMs(latency);
        message.setCreatedAt(timestamp);
        messages.save(message);
        return message;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ConversationSummary> list() {
        var history = conversations.findByUser_IdOrderByUpdatedAtDescIdDesc(user().getId(),
                PageRequest.of(0, historyLimits.getConversationMaxRecords() + 1));
        if (history.size() > historyLimits.getConversationMaxRecords()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Conversation history exceeds " + historyLimits.getConversationMaxRecords() + " conversations.");
        }
        return history.stream().map(this::summary).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<MessageResponse> messages(UUID id) {
        owned(id, user().getId(), false);
        var history = messages.findByConversation_IdOrderByIdAsc(id,
                PageRequest.of(0, historyLimits.getMessageMaxRecords() + 1));
        if (history.size() > historyLimits.getMessageMaxRecords()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Conversation history exceeds " + historyLimits.getMessageMaxRecords() + " messages.");
        }
        return history.stream().map(value -> message(value, id)).toList();
    }

    @Override
    @Transactional
    public void delete(UUID id) {
        var conversation = owned(id, user().getId(), true);
        messages.deleteByConversation_Id(id);
        messages.flush();
        conversations.delete(conversation);
    }

    private ConversationSummary summary(AgentConversation value) {
        return new ConversationSummary(value.getId(), value.getZoneCode(), value.getTitle(), value.getCreatedAt(),
                value.getUpdatedAt());
    }

    private MessageResponse message(AgentMessage value, UUID conversationId) {
        List<ToolInvocationRecorder.Invocation> tools = storedTools(value.getToolsUsed());
        return new MessageResponse(value.getId(), value.getRole(), value.getContent(), value.getModelUsed(), tools,
                value.getLatencyMs(), value.getCreatedAt(),
                citations(value.getKnowledgeEvidence(), conversationId, value.getId()),
                value.getRole() == AgentMessage.Role.ASSISTANT ? careActions(tools) : List.of());
    }

    private List<CareAction> careActions(List<ToolInvocationRecorder.Invocation> tools) {
        return careActions == null ? List.of() : careActions.project(tools);
    }

    private List<ToolInvocationRecorder.Invocation> storedTools(String document) {
        if (document == null || document.isBlank() || document.length() > 262144) {
            return List.of();
        }
        try {
            List<ToolInvocationRecorder.Invocation> parsed = json.readValue(document,
                    json.getTypeFactory().constructCollectionType(List.class, ToolInvocationRecorder.Invocation.class));
            return parsed == null ? List.of() : parsed.stream().filter(Objects::nonNull).toList();
        } catch (RuntimeException malformed) {
            log.warn("Agent stored tool metadata unavailable; private payload withheld");
            return List.of();
        }
    }
}
