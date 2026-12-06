package ctu.project.duricare.notification.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionTemplate;

import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.notification.config.NotificationProperties;
import ctu.project.duricare.notification.dto.NotificationDtos.IntentState;
import ctu.project.duricare.notification.dto.NotificationDtos.LinkCreated;
import ctu.project.duricare.notification.dto.NotificationDtos.SubscriptionView;
import ctu.project.duricare.notification.dto.NotificationDtos.Subscriptions;
import ctu.project.duricare.notification.dto.NotificationDtos.TelegramState;
import ctu.project.duricare.notification.dto.NotificationModels.Actor;
import ctu.project.duricare.notification.dto.NotificationModels.Binding;
import ctu.project.duricare.notification.dto.NotificationModels.Subscription;
import ctu.project.duricare.notification.exception.NotificationFailure;
import ctu.project.duricare.notification.repository.NotificationRepository;

public class NotificationService implements INotificationService {
    private final NotificationRepository repository;
    private final NotificationAccess access;
    private final NotificationPolicy policy;
    private final NotificationProperties properties;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public NotificationService(NotificationRepository repository, NotificationAccess access, NotificationPolicy policy,
            NotificationProperties properties, TransactionTemplate transactions, Clock clock) {
        this.repository = repository;
        this.access = access;
        this.policy = policy;
        this.properties = properties;
        this.transactions = transactions;
        this.clock = clock;
    }

    private <T> T execute(boolean write, Function<Actor, T> action) {
        // Check current account and role before revealing feature/schema state.
        try {
            access.current(false);
            policy.requireReady();
            return transactions.execute(tx -> action.apply(access.current(write)));
        } catch (DataIntegrityViolationException conflict) {
            throw new NotificationFailure(409, "NF_LINK_CONFLICT");
        } catch (DataAccessException unavailable) {
            throw new NotificationFailure(503, "NF_STORE_UNAVAILABLE");
        }
    }

    @Override
    public TelegramState state() {
        return execute(false, actor -> state(actor, repository.binding(actor, false, false, clock.instant())));
    }

    private TelegramState state(Actor actor, Binding binding) {
        String status = binding.status();
        if (status.equals("UNLINKED") && repository.pending(actor.id(), clock.instant())) {
            status = "PENDING";
        }
        if ((status.equals("ACTIVE") || status.equals("BLOCKED")) && actor.epoch() != binding.epoch()) {
            status = "RELINK_REQUIRED";
        }
        return new TelegramState(status, Long.toString(binding.generation()), masked(binding.chatId()));
    }

    @Override
    public LinkCreated createLink() {
        return execute(true, actor -> {
            Instant now = clock.instant();
            Binding binding = repository.binding(actor, true, true, now);
            repository.revokeIntents(actor.id(), now);
            byte[] secret = new byte[32];
            random.nextBytes(secret);
            String token = Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
            UUID id = UUID.randomUUID();
            repository.insertIntent(id, actor, binding, hash(token), now);
            return new LinkCreated(id, "0", now.plusSeconds(600),
                    "https://t.me/" + properties.botUsername() + "?start=dc_" + token);
        });
    }

    @Override
    public IntentState intent(UUID id) {
        return execute(false, actor -> {
            var intent = repository.intent(id, actor.id(), false);
            String status = intent.status();
            if ((status.equals("ISSUED") || status.equals("CANDIDATE"))
                    && !intent.expiresAt().isAfter(clock.instant())) {
                status = "EXPIRED";
            }
            return new IntentState(id, status, Long.toString(intent.version()),
                    Long.toString(intent.bindingGeneration()), intent.expiresAt(), intent.label());
        });
    }

    @Override
    public TelegramState confirm(UUID id, long expectedVersion, long expectedBindingVersion) {
        return execute(true, actor -> {
            var binding = repository.binding(actor, true, true, clock.instant());
            var intent = repository.intent(id, actor.id(), true);
            if (intent.status().equals("CONFIRMED") && binding.status().equals("ACTIVE")
                    && intent.bindingGeneration() < Long.MAX_VALUE
                    && binding.generation() == intent.bindingGeneration() + 1
                    && java.util.Objects.equals(binding.chatId(), intent.chatId()) && actor.epoch() == intent.epoch()) {
                return state(actor, binding);
            }
            if (!intent.expiresAt().isAfter(clock.instant())) {
                throw new NotificationFailure(410, "NF_LINK_EXPIRED");
            }
            if (intent.version() != expectedVersion || binding.generation() != expectedBindingVersion
                    || intent.bindingGeneration() != binding.generation()) {
                throw NotificationFailure.conflict();
            }
            if (!intent.status().equals("CANDIDATE") || intent.chatId() == null || intent.epoch() != actor.epoch()) {
                throw new NotificationFailure(409, "NF_LINK_REQUIRED");
            }
            repository.activate(actor, intent, binding, clock.instant());
            return state(actor, repository.binding(actor, false, false, clock.instant()));
        });
    }

    @Override
    public TelegramState disconnect(long expectedBindingVersion) {
        return execute(true, actor -> {
            var binding = repository.binding(actor, false, true, clock.instant());
            if (binding.generation() != expectedBindingVersion) {
                throw NotificationFailure.conflict();
            }
            repository.disconnect(actor.id(), clock.instant());
            return state(actor, repository.binding(actor, false, false, clock.instant()));
        });
    }

    @Override
    public Subscriptions subscriptions(Long farm, long after, int limit) {
        if (limit < 1 || limit > 100 || after < 0) {
            throw NotificationFailure.invalid();
        }
        return execute(false, actor -> {
            if (actor.role().equals("OWNER") && farm != null && !farm.equals(actor.farmId())) {
                throw new ForbiddenException();
            }
            List<Subscription> rows = repository.zones(actor, farm, after, limit + 1, true);
            String next = rows.size() > limit ? Long.toString(rows.get(limit - 1).zoneId()) : null;
            return new Subscriptions(rows.stream().limit(limit).map(NotificationService::view).toList(), next);
        });
    }

    @Override
    public SubscriptionView subscribe(long zone, long version, boolean hard, boolean agentic) {
        return execute(true, actor -> {
            var binding = repository.binding(actor, false, true, clock.instant());
            return change(actor, binding, zone, version, hard, agentic);
        });
    }

    SubscriptionView change(Actor actor, Binding binding, long zone, long version, boolean hard, boolean agentic) {
        if ((hard || agentic) && (!binding.status().equals("ACTIVE") || actor.epoch() != binding.epoch())) {
            throw new NotificationFailure(409, "NF_LINK_REQUIRED");
        }
        repository.subscribe(actor, zone, version, hard, agentic, clock.instant());
        return view(repository.subscription(actor, zone));
    }

    public static SubscriptionView view(Subscription value) {
        return new SubscriptionView(Long.toString(value.zoneId()), value.zoneCode(), Long.toString(value.farmId()),
                value.hardAlerts(), value.agenticAlerts(), Long.toString(value.version()));
    }

    public static byte[] hash(String value) {
        return hash(value.getBytes(StandardCharsets.UTF_8));
    }

    public static byte[] hash(byte[] value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable");
        }
    }

    public static String masked(Long chatId) {
        if (chatId == null) {
            return null;
        }
        String value = Long.toString(chatId);
        return "Telegram · …" + value.substring(Math.max(0, value.length() - 4));
    }
}
