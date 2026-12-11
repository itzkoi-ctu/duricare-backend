package ctu.project.duricare.care.planning.ai.service;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Future;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import org.springframework.dao.DataAccessException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.care.planning.ai.client.CareAiModelClient;
import ctu.project.duricare.care.planning.ai.config.CareAiSettings;
import ctu.project.duricare.care.planning.ai.dto.CareAiView;
import ctu.project.duricare.care.planning.ai.repository.CareAiCatalog;
import ctu.project.duricare.care.planning.ai.repository.CareAiProposalRepository;
import ctu.project.duricare.care.planning.config.CarePlanSettings;
import ctu.project.duricare.care.planning.exception.CarePlanFailure;
import ctu.project.duricare.care.planning.repository.CarePlanRepository;
import ctu.project.duricare.care.planning.service.CareCommandCodec;
import ctu.project.duricare.care.planning.service.CarePlanAccess;
import ctu.project.duricare.care.planning.service.CarePlanDocuments;
import ctu.project.duricare.care.planning.service.CareValue;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.security.CurrentUserContext;

/** Durable admission and one-dispatch lifecycle. No network occurs while holding database locks. */
public final class CareAiProposalService implements ICareAiService, AutoCloseable {
    private record Transport(long epoch, AtomicBoolean cancelled, AtomicReference<Future<?>> retrieval) {
        void abort() {
            cancelled.set(true);
            var future = retrieval.get();
            if (future != null) {
                future.cancel(true);
            }
        }
    }
    private final CarePlanRepository care;
    private final CareAiProposalRepository jobs;
    private final CarePlanAccess access;
    private final CurrentUserContext users;
    private final CareAiSettings settings;
    private final CarePlanSettings main;
    private final PlatformTransactionManager manager;
    private final CareAiContextCollector collector;
    private final CareAiKnowledgePort knowledge;
    private final CareAiWeatherPort weather;
    private final CareAiModelClient model;
    private final Clock clock;
    private final Map<String, Transport> transports = new ConcurrentHashMap<>();
    private final ThreadPoolExecutor retrieval = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new SynchronousQueue<>(), action -> {
                var thread = new Thread(action, "care-ai-evidence");
                thread.setDaemon(true);
                return thread;
            }, new ThreadPoolExecutor.AbortPolicy());

    public CareAiProposalService(CarePlanRepository care, CurrentUserContext users, CareAiSettings settings,
            CarePlanSettings main, PlatformTransactionManager manager, CareAiContextCollector collector,
            CareAiKnowledgePort knowledge, CareAiWeatherPort weather, CareAiModelClient model, Clock clock) {
        this.care = care;
        this.jobs = new CareAiProposalRepository(care);
        this.access = new CarePlanAccess(users, care);
        this.users = users;
        this.settings = settings;
        this.main = main;
        this.manager = manager;
        this.collector = collector;
        this.knowledge = knowledge;
        this.weather = weather;
        this.model = model;
        this.clock = clock;
    }

    public <T> T transaction(boolean snapshot, Supplier<T> work) {
        return transaction(snapshot, snapshot ? CareAiTransactionDiagnostics.Phase.SNAPSHOT
                : CareAiTransactionDiagnostics.Phase.MUTATION, work);
    }

    private <T> T transaction(boolean snapshot, CareAiTransactionDiagnostics.Phase phase, Supplier<T> work) {
        var tx = new TransactionTemplate(manager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.setIsolationLevel(snapshot
                ? TransactionDefinition.ISOLATION_REPEATABLE_READ
                : TransactionDefinition.ISOLATION_READ_COMMITTED);
        tx.setReadOnly(snapshot);
        tx.setTimeout(10);
        try {
            return tx.execute(status -> work.get());
        } catch (DataAccessException | TransactionException unavailable) {
            CareAiTransactionDiagnostics.record(phase, unavailable);
            throw new CareAiFailure(503, "CCPA_SCHEMA_NOT_READY");
        }
    }

    @Override
    public Admission create(byte[] body) {
        var decoded = CareAiProtocol.decode(body, 262144);
        if (!decoded.isObject()) {
            throw new CareAiFailure(400, "CCPA_INVALID_REQUEST");
        }
        var request = (ObjectNode) decoded;
        if (request.path("objective").isString()) {
            request.put("objective",
                    Normalizer.normalize(request.get("objective").asString().strip(), Normalizer.Form.NFC));
        }
        var parsed = CareAiProtocol.request(request, clock, false);
        long farm = Long.parseLong(parsed.farmId()), zone = Long.parseLong(parsed.zoneId());
        access.authorize(farm, zone, false);
        return transaction(false, () -> {
            var actor = access.authorize(farm, zone, true);
            requireInstalled();
            String hash = CareAiProtocol.hash("CCP-AI-REQUEST-1", request);
            var old = jobs.find(actor.id(), parsed.operationId(), true);
            if (old.isPresent()) {
                if (!hash.equals(old.get().get("request_hash"))) {
                    throw new CareAiFailure(409, "CCPA_OPERATION_REUSE");
                }
                return new Admission(view(old.get()), true);
            }
            if (!main.enabled() || !settings.enabled()) {
                throw new CareAiFailure(503, "CCPA_DISABLED");
            }
            CareAiProtocol.request(request, clock, true);
            CareAiCatalog.verify(care);
            var profile = care.profile(zone).orElseThrow(() -> new CareAiFailure(422, "CCPA_NEEDS_INPUT"));
            var cycle = care.cycle(zone, true).orElseThrow(() -> new CareAiFailure(422, "CCPA_NEEDS_INPUT"));
            if (!profile.get("snapshot_hash").equals(parsed.expectedProfileHash())
                    || !cycle.get("version").toString().equals(parsed.expectedCycleVersion())) {
                throw new CareAiFailure(409, "CCPA_STALE_CONTEXT");
            }
            CareAiContextCollector.requireCycleWindow(request, cycle);
            jobs.reserveAdmission(actor.id(), clock.instant().atOffset(ZoneOffset.UTC).toLocalDate(),
                    settings.maxActorJobsPerUtcDay());
            jobs.create(actor.id(), parsed.operationId(), farm, zone, hash, CareCommandCodec.canonical(request),
                    request, clock.instant());
            return new Admission(view(jobs.find(actor.id(), parsed.operationId(), false).orElseThrow()), false);
        });
    }

    @Override
    public CareAiView read(long farm, long zone, UUID id) {
        access.authorize(farm, zone, false);
        return transaction(true, () -> {
            var actor = access.authorize(farm, zone, false);
            requireInstalled();
            var row = jobs.find(actor.id(), id, false).orElseThrow(() -> new CareAiFailure(404, "not_found"));
            scope(row, farm, zone);
            return view(row).withProspectiveBudget(new CareAiBudgetPreview(collector, knowledge, weather, clock)
                    .read(actor, row));
        });
    }

    @Override
    public CareAiView cancel(long farm, long zone, UUID id, long version) {
        access.authorize(farm, zone, false);
        return transaction(false, () -> {
            var actor = access.authorize(farm, zone, true);
            requireInstalled();
            var row = jobs.find(actor.id(), id, true).orElseThrow(() -> new CareAiFailure(404, "not_found"));
            scope(row, farm, zone);
            if ("ADOPTED".equals(row.get("state")) || "CANCELLED".equals(row.get("state"))) {
                return view(row);
            }
            if (CarePlanRepository.number(row, "version") != version) {
                throw new CareAiFailure(409, "CCPA_STALE_CONTEXT");
            }
            jobs.cancel(row, clock.instant());
            var transport = transports.get(key(row));
            if (transport != null && transport.epoch() == CarePlanRepository.number(row, "fence_epoch")) {
                transport.abort();
            }
            return view(jobs.find(actor.id(), id, false).orElseThrow());
        });
    }

    private void requireInstalled() {
        if (!jobs.installed()) {
            throw new CareAiFailure(503, settings.enabled() ? "CCPA_SCHEMA_NOT_READY" : "CCPA_DISABLED");
        }
    }

    private static void scope(Map<String, Object> row, long farm, long zone) {
        if (CarePlanRepository.number(row, "farm_id") != farm || CarePlanRepository.number(row, "zone_id") != zone) {
            throw new CareAiFailure(404, "not_found");
        }
    }

    public void maintain() {
        transaction(false, () -> {
            if (jobs.installed()) {
                jobs.sweep(clock.instant());
                transports.forEach((key, transport) -> {
                    String[] identity = key.split(":", 2);
                    var row = jobs.find(Long.parseLong(identity[0]), UUID.fromString(identity[1]), false);
                    if (row.isEmpty() || !CareAiProtocol.ACTIVE.contains(row.get().get("state"))
                            || CarePlanRepository.number(row.get(), "fence_epoch") != transport.epoch()) {
                        transport.abort();
                    }
                });
            }
            return null;
        });
    }

    public void tick() {
        var hints = transaction(false, () -> {
            if (!jobs.installed()) {
                return List.<Map<String, Object>>of();
            }
            jobs.sweep(clock.instant());
            return settings.enabled() && main.enabled() ? jobs.due() : List.<Map<String, Object>>of();
        });
        for (var hint : hints) {
            if (transaction(false, () -> jobs.claim(hint, clock.instant()))) {
                process(hint);
                return;
            }
        }
    }

    private void process(Map<String, Object> hint) {
        var row = transaction(true,
                () -> jobs.find(CarePlanRepository.number(hint, "actor_id"), (UUID) hint.get("proposal_id"), false)
                        .orElseThrow());
        var transport = new Transport(CarePlanRepository.number(row, "fence_epoch"), new AtomicBoolean(),
                new AtomicReference<>());
        if (transports.putIfAbsent(key(row), transport) != null) {
            return;
        }
        try {
            var identity = transaction(true, () -> identity(row));
            try (var ignored = users.withIdentity(identity)) {
                var request = CarePlanRepository.json(row, "request_document");
                long started = System.nanoTime();
                var context = transaction(true, () -> {
                    access.authorize(CarePlanRepository.number(row, "farm_id"),
                            CarePlanRepository.number(row, "zone_id"), false);
                    return collector.capture(CarePlanRepository.number(row, "zone_id"), request);
                });
                // Weather revalidation must use the exact instant that produced the original snapshot.
                Instant weatherAsOf = clock.instant();
                context.put("weatherAsOf", weatherAsOf.toString());
                context.set("weather", weather.snapshot(CarePlanRepository.number(row, "farm_id"), weatherAsOf));
                context.put("weatherHash", CareAiContextCollector.weatherHash(context.get("weather")));
                if (System.nanoTime() - started > TimeUnit.SECONDS.toNanos(15)) {
                    throw new CareAiFailure(422, "CCPA_NEEDS_INPUT");
                }
                context.put("factsHash", CareAiContextCollector.factsHash(context));
                if (context.toString().getBytes(StandardCharsets.UTF_8).length > 49152) {
                    throw new CareAiFailure(422, "CCPA_NEEDS_INPUT");
                }
                if (!reserve(row, "EMBEDDING")) {
                    return;
                }
                var references = context.get("envelope").isNull()
                        ? CareCommandCodec.JSON.createArrayNode()
                        : context.get("envelope").get("sourceReferences");
                var future = retrieval.submit(() -> {
                    try (var inherited = users.withIdentity(identity)) {
                        if (transport.cancelled().get()) {
                            throw new CareAiFailure(409, "CCPA_PROVIDER_UNKNOWN");
                        }
                        return knowledge.retrieve(context.get("profile").get("growthStage").asString(), references);
                    }
                });
                transport.retrieval().set(future);
                if (transport.cancelled().get()) {
                    future.cancel(true);
                }
                JsonNode sources;
                try {
                    sources = future.get(35, TimeUnit.SECONDS);
                } catch (Exception unavailable) {
                    future.cancel(true);
                    throw new CareAiFailure(422, "CCPA_EVIDENCE_UNAVAILABLE");
                }
                context.set("sources", sources);
                context.put("capturedAt", clock.instant().toString());
                if (context.toString().getBytes(StandardCharsets.UTF_8).length > 49152) {
                    throw new CareAiFailure(422, "CCPA_NEEDS_INPUT");
                }
                transaction(false, () -> {
                    jobs.settleAttempt(row, "EMBEDDING", "RETURNED", null, null, null, clock.instant());
                    return null;
                });
                // Check bounded trusted prompt binding before reserving the sole completion attempt.
                CareAiPrompt.system(context);
                if (!change(row, "GENERATING", context, null, null)) {
                    return;
                }
                var generating = transaction(true, () -> jobs
                        .find(CarePlanRepository.number(hint, "actor_id"), (UUID) hint.get("proposal_id"), false)
                        .orElseThrow());
                if (!reserve(generating, "COMPLETION")) {
                    return;
                }
                var reply = model.generate(context.toString(), transport.cancelled());
                transaction(false, () -> {
                    jobs.settleAttempt(generating, "COMPLETION", Settle.status(reply.disposition()), reply.model(),
                            reply.inputTokens(), reply.outputTokens(), clock.instant());
                    return null;
                });
                if (reply.diagnostic() != null) {
                    reply.diagnostic().record(CarePlanRepository.number(hint, "actor_id"),
                            (UUID) hint.get("proposal_id"), CarePlanRepository.number(generating, "version"),
                            transport.epoch(), null);
                }
                if (!"RETURNED".equals(reply.disposition())) {
                    String failedState = switch (reply.disposition()) {
                        case "UNKNOWN" -> "UNKNOWN";
                        case "INVALID" -> "INVALID_OUTPUT";
                        default -> "PROVIDER_FAILED";
                    };
                    String failedCode = switch (failedState) {
                        case "UNKNOWN" -> "CCPA_PROVIDER_UNKNOWN";
                        case "INVALID_OUTPUT" -> "CCPA_INVALID_OUTPUT";
                        default -> "CCPA_PROVIDER_FAILED";
                    };
                    change(generating, failedState, null, null, failedCode);
                    return;
                }
                if (!change(generating, "VALIDATING", null, null, null)) {
                    return;
                }
                var validating = transaction(true, () -> jobs
                        .find(CarePlanRepository.number(hint, "actor_id"), (UUID) hint.get("proposal_id"), false)
                        .orElseThrow());
                JsonNode candidate;
                ObjectNode result;
                try {
                    candidate = CareAiProtocol.decode(reply.content().getBytes(StandardCharsets.UTF_8), 65536);
                    result = new CareAiProposalValidator(clock).validate(candidate, context);
                } catch (CareAiFailure | CarePlanFailure refused) {
                    CareAiOutputDiagnostic diagnostic = refused instanceof CareAiFailure ai ? ai.diagnostic() : null;
                    if (diagnostic == null) {
                        diagnostic = new CareAiOutputDiagnostic(CareAiOutputDiagnostic.Reason.DOMAIN_VALIDATION,
                                CareAiOutputDiagnostic.Field.DOCUMENT, -1);
                    }
                    diagnostic.record(CarePlanRepository.number(hint, "actor_id"), (UUID) hint.get("proposal_id"),
                            CarePlanRepository.number(validating, "version"), transport.epoch(), reply.content());
                    throw refused;
                }
                // Actor-owned, expiring server evidence is reviewable; model-authored handles alone are insufficient.
                result.set("evidence", context.get("sources").deepCopy());
                var inputBasis = CarePlanDocuments.object();
                for (String field : new String[]{"profile", "ledger", "observations", "history", "weather",
                        "weatherAsOf", "observationQuality"}) {
                    inputBasis.set(field, context.get(field).deepCopy());
                }
                result.set("inputBasis", inputBasis);
                result.put("modelUsed", reply.model());
                result.set("missingInputs", candidate.get("missingInputs").deepCopy());
                result.set("checks",
                        CarePlanDocuments.object().put("structural", "PASS").put("semantics", "NOT_ASSESSED")
                                .put("humanReviewRequired", true).put("numeric",
                                        result.has("normalizedDraft")
                                                && result.get("normalizedDraft").path("numeric").asBoolean()
                                                        ? "REVIEWED_BOUNDS_PASS"
                                                        : "NOT_APPLICABLE"));
                var usage = CarePlanDocuments.object().put("semantics", "PROVIDER_REPORTED_OR_UNKNOWN");
                if (reply.inputTokens() == null) {
                    usage.putNull("inputTokens");
                } else {
                    usage.put("inputTokens", reply.inputTokens().toString());
                }
                if (reply.outputTokens() == null) {
                    usage.putNull("outputTokens");
                } else {
                    usage.put("outputTokens", reply.outputTokens().toString());
                }
                result.set("usage", usage);
                String state = result.get("disposition").asString();
                transaction(false, CareAiTransactionDiagnostics.Phase.FINAL_EVIDENCE_ADMISSION, () -> {
                    var current = current(validating);
                    if (current == null) {
                        return null;
                    }
                    access.authorize(CarePlanRepository.number(current, "farm_id"),
                            CarePlanRepository.number(current, "zone_id"), true);
                    var fresh = collector.capture(CarePlanRepository.number(current, "zone_id"), request);
                    if (!context.get("weatherHash").asString()
                            .equals(CareAiContextCollector
                                    .weatherHash(weather.snapshot(CarePlanRepository.number(current, "farm_id"),
                                            Instant.parse(context.get("weatherAsOf").asString()))))) {
                        throw new CareAiFailure(409, "CCPA_STALE_CONTEXT");
                    }
                    collector.requireFresh(CarePlanRepository.number(current, "zone_id"), context, fresh);
                    knowledge.admit(sources, () -> {
                        jobs.transition(current, state, clock.instant(), null, result, null);
                        return null;
                    });
                    return null;
                });
            }
        } catch (CareAiFailure | CarePlanFailure refused) {
            String code = refused.getMessage();
            fail(hint, transport.epoch(), code != null && code.startsWith("CCPA_") ? code : "CCPA_VALIDATION_FAILED");
        } catch (Exception unavailable) {
            fail(hint, transport.epoch(), "CCPA_PROVIDER_UNKNOWN");
        } finally {
            transport.abort();
            transports.remove(key(hint), transport);
        }
    }

    private CurrentUserContext.Identity identity(Map<String, Object> row) {
        var actor = jobs.actor(CarePlanRepository.number(row, "actor_id"));
        if (!actor.get("owner_auth_version").equals(row.get("actor_auth_version"))
                || !Boolean.TRUE.equals(actor.get("enabled"))
                || !Set.of("ADMIN", "OWNER").contains(actor.get("role"))) {
            throw new CareAiFailure(403, "forbidden");
        }
        return new CurrentUserContext.Identity(actor.get("email").toString(),
                Role.valueOf(actor.get("role").toString()),
                actor.get("farm_id") == null ? null : ((Number) actor.get("farm_id")).longValue(), false);
    }

    private boolean reserve(Map<String, Object> expected, String kind) {
        return transaction(false, () -> {
            var row = current(expected);
            if (row == null) {
                return false;
            }
            access.authorize(CarePlanRepository.number(row, "farm_id"), CarePlanRepository.number(row, "zone_id"),
                    true);
            CareAiCatalog.verify(care);
            jobs.reserveAttempt(row, kind, clock.instant());
            return true;
        });
    }

    private boolean change(Map<String, Object> expected, String state, JsonNode context, JsonNode result,
            String error) {
        return transaction(false, () -> {
            var row = current(expected);
            if (row == null) {
                return false;
            }
            jobs.transition(row, state, clock.instant(), context, result, error);
            return true;
        });
    }

    private Map<String, Object> current(Map<String, Object> expected) {
        access.authorize(CarePlanRepository.number(expected, "farm_id"), CarePlanRepository.number(expected, "zone_id"),
                true);
        var row = jobs.find(CarePlanRepository.number(expected, "actor_id"), (UUID) expected.get("proposal_id"), true)
                .orElseThrow();
        return CareAiProtocol.ACTIVE.contains(row.get("state")) && row.get("version").equals(expected.get("version"))
                && row.get("fence_epoch").equals(expected.get("fence_epoch")) && row.get("lease_until") != null
                && ((Timestamp) row.get("lease_until")).toInstant().isAfter(clock.instant()) ? row : null;
    }

    private void fail(Map<String, Object> hint, long epoch, String code) {
        transaction(false, () -> {
            var row = jobs.find(CarePlanRepository.number(hint, "actor_id"), (UUID) hint.get("proposal_id"), true)
                    .orElseThrow();
            if (CareAiProtocol.ACTIVE.contains(row.get("state"))
                    && CarePlanRepository.number(row, "fence_epoch") == epoch) {
                String state = switch (code) {
                    case "CCPA_NEEDS_INPUT", "CCPA_WINDOW_OUTSIDE_CYCLE" -> "NEEDS_INPUT";
                    case "CCPA_NO_APPROVED_ENVELOPE" -> "BLOCKED_RULE";
                    case "CCPA_EVIDENCE_UNAVAILABLE" -> "BLOCKED_EVIDENCE";
                    case "CCPA_PROVIDER_UNKNOWN" -> "UNKNOWN";
                    case "CCPA_INVALID_OUTPUT" -> "INVALID_OUTPUT";
                    default -> "VALIDATION_FAILED";
                };
                if (!"CAPTURING".equals(row.get("state")) && Set.of("NEEDS_INPUT", "BLOCKED_RULE").contains(state)) {
                    state = "VALIDATION_FAILED";
                }
                jobs.transition(row, state, clock.instant(), null, null, code);
            }
            return null;
        });
    }

    private CareAiView view(Map<String, Object> row) {
        return new CareAiView("CCP-AI-1", row.get("proposal_id").toString(), row.get("farm_id").toString(),
                row.get("zone_id").toString(), row.get("state").toString(), row.get("version").toString(),
                ((Timestamp) row.get("created_at")).toInstant(),
                row.get("captured_at") == null ? null : ((Timestamp) row.get("captured_at")).toInstant(),
                row.get("expires_at") == null ? null : ((Timestamp) row.get("expires_at")).toInstant(),
                CareAiProtocol.ACTIVE.contains(row.get("state")) ? 2 : 0, (String) row.get("context_hash"),
                (String) row.get("result_hash"), (String) row.get("safe_error"),
                "ADOPTED".equals(row.get("state"))
                        ? jobs.adoptionOperation(CarePlanRepository.number(row, "actor_id"),
                                (UUID) row.get("proposal_id"))
                        : null,
                row.get("result_document") == null ? null : CarePlanRepository.json(row, "result_document"));
    }

    private static String key(Map<String, Object> row) {
        return row.get("actor_id") + ":" + row.get("proposal_id");
    }

    private static final class Settle {
        static String status(String disposition) {
            return "RETURNED".equals(disposition) ? "RETURNED" : "UNKNOWN".equals(disposition) ? "UNKNOWN" : "FAILED";
        }
    }

    @Override
    public void close() {
        transports.values().forEach(transport -> transport.cancelled().set(true));
        retrieval.shutdownNow();
    }
}
