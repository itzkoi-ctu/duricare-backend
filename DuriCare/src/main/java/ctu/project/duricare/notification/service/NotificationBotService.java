package ctu.project.duricare.notification.service;

import java.security.MessageDigest;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.dao.DataAccessException;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.notification.dto.BotReply;
import ctu.project.duricare.notification.dto.NotificationInput;
import ctu.project.duricare.notification.dto.NotificationModels.Actor;
import ctu.project.duricare.notification.dto.NotificationModels.Binding;
import ctu.project.duricare.notification.exception.NotificationFailure;
import ctu.project.duricare.notification.repository.NotificationRepository;

public final class NotificationBotService {
    private final NotificationRepository repository;
    private final NotificationAccess access;
    private final NotificationService service;
    private final NotificationPolicy policy;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public NotificationBotService(NotificationRepository repository, NotificationAccess access,
            NotificationService service, NotificationPolicy policy, TransactionTemplate transactions, Clock clock) {
        this.repository = repository;
        this.access = access;
        this.service = service;
        this.policy = policy;
        this.transactions = transactions;
        this.clock = clock;
    }

    /** Returns a reply only after durable update processing commits. A duplicate never reapplies the action. */
    public BotReply receive(byte[] bytes) {
        policy.requireReady();
        var update = NotificationInput.object(bytes, 65536);
        long id = number(update.path("update_id"), true);
        try {
            return transactions.execute(tx -> {
                byte[] hash = NotificationService.hash(bytes);
                byte[] existing = repository.reserveUpdate(id, hash, clock.instant());
                if (existing != null) {
                    if (!MessageDigest.isEqual(existing, hash)) {
                        throw NotificationFailure.conflict();
                    }
                    return null;
                }
                var callback = update.path("callback_query");
                boolean button = callback.isObject();
                var message = button ? callback.path("message") : update.path("message");
                if (!message.path("chat").path("type").asString("").equals("private")) {
                    return null;
                }
                long chat = number(message.path("chat").path("id"), false);
                var from = button ? callback.path("from") : message.path("from");
                if (number(from.path("id"), false) != chat) {
                    return null;
                }
                try {
                    return button
                            ? button(chat, callback.path("data").asString(""))
                            : command(chat, message.path("text").asString(""));
                } catch (ForbiddenException denied) {
                    return reply(chat, "Bạn không có quyền thao tác. Hãy kiểm tra liên kết trong DuriCare.");
                } catch (NotificationFailure invalid) {
                    return reply(chat, "Cài đặt hoặc liên kết đã thay đổi. Mở DuriCare để kiểm tra lại.");
                }
            });
        } catch (DataAccessException unavailable) {
            throw new NotificationFailure(503, "NF_STORE_UNAVAILABLE");
        }
    }

    private BotReply command(long chat, String text) {
        if (text.matches("/start dc_[A-Za-z0-9_-]{43}")) {
            var observed = repository.intentByHash(NotificationService.hash(text.substring(10)));
            if (observed.isEmpty()) {
                return reply(chat, "Link không còn hiệu lực. Tạo link mới trong DuriCare.");
            }
            Actor actor = access.background(observed.get().actorId(), true);
            repository.binding(actor, true, true, clock.instant());
            var intent = repository.intent(observed.get().id(), actor.id(), true);
            if (!intent.status().equals("ISSUED") || !intent.expiresAt().isAfter(clock.instant())
                    || intent.epoch() != actor.epoch()) {
                return reply(chat, "Link không còn hiệu lực. Tạo link mới trong DuriCare.");
            }
            repository.candidate(intent.id(), chat, clock.instant());
            return reply(chat, "Quay lại DuriCare để xác nhận đúng tài khoản Telegram. Chưa bật nhận cảnh báo.");
        }
        if (text.equals("/help")) {
            return reply(chat, "Liên kết từ DuriCare, sau đó dùng /zones để chọn khu vực. /stop để ngừng nhận.");
        }
        Long id = repository.actorByChat(chat).orElse(null);
        if (id == null) {
            return reply(chat, "Hãy đăng nhập DuriCare và chọn Liên kết Telegram trước.");
        }
        Actor actor = access.background(id, true);
        Binding binding = active(actor, chat);
        if (text.equals("/zones") || text.equals("/settings") || text.equals("/start")) {
            return menu(actor, binding, chat, 0);
        }
        if (text.equals("/stop")) {
            return new BotReply(Long.toString(chat), "Ngắt Telegram và ngừng toàn bộ cảnh báo cá nhân?",
                    Map.of("inline_keyboard", List.of(List.of(key("Xác nhận ngừng nhận", binding.generation(), 0, 0, 4),
                            key("Quay lại", binding.generation(), 0, 0, 5)))));
        }
        return reply(chat, "Dùng /zones để chọn khu vực. Không cần gửi email, mã zone hoặc mật khẩu.");
    }

    private Binding active(Actor actor, long chat) {
        Binding binding = repository.binding(actor, false, true, clock.instant());
        if (!binding.status().equals("ACTIVE") || binding.epoch() != actor.epoch() || binding.chatId() == null
                || binding.chatId() != chat) {
            throw new ForbiddenException();
        }
        return binding;
    }

    private BotReply button(long chat, String data) {
        var callback = NotificationInput.callback(data);
        long id = repository.actorByChat(chat).orElseThrow(ForbiddenException::new);
        Actor actor = access.background(id, true);
        Binding binding = active(actor, chat);
        if (binding.generation() != callback.generation()) {
            throw NotificationFailure.conflict();
        }
        if (callback.action() == 4) {
            if (callback.zoneId() != 0 || callback.version() != 0) {
                throw NotificationFailure.invalid();
            }
            repository.disconnect(id, clock.instant());
            return reply(chat, "Đã ngừng nhận thông báo cá nhân và ngắt liên kết Telegram.");
        }
        if (callback.action() == 5) {
            return menu(actor, binding, chat, callback.zoneId());
        }
        if (callback.zoneId() <= 0) {
            throw NotificationFailure.invalid();
        }
        var current = repository.subscription(actor, callback.zoneId());
        boolean hard = callback.action() <= 1 ? callback.action() == 0 : current.hardAlerts();
        boolean agentic = callback.action() >= 2 ? callback.action() == 2 : current.agenticAlerts();
        service.change(actor, binding, callback.zoneId(), callback.version(), hard, agentic);
        return menu(actor, binding, chat, 0);
    }

    private BotReply menu(Actor actor, Binding binding, long chat, long after) {
        var zones = repository.zones(actor, null, after, 11, false);
        List<List<Map<String, String>>> keys = new ArrayList<>();
        StringBuilder text = new StringBuilder("Chọn khu vực nhận cảnh báo (chỉ các khu vực được quyền xem):\n");
        for (var zone : zones.stream().limit(10).toList()) {
            String code = zone.zoneCode().replaceAll("[\\p{Cntrl}]", " ");
            if (code.length() > 80) {
                code = code.substring(0, 80);
            }
            text.append("\n").append(code).append(" — ngưỡng: ").append(zone.hardAlerts() ? "Bật" : "Tắt")
                    .append(", AI: ").append(zone.agenticAlerts() ? "Bật" : "Tắt");
            keys.add(List.of(key(code + (zone.hardAlerts() ? " · Tắt ngưỡng" : " · Bật ngưỡng"), binding.generation(),
                    zone.zoneId(), zone.version(), zone.hardAlerts() ? 1 : 0)));
            keys.add(List.of(key(code + (zone.agenticAlerts() ? " · Tắt AI" : " · Bật AI"), binding.generation(),
                    zone.zoneId(), zone.version(), zone.agenticAlerts() ? 3 : 2)));
        }
        if (zones.isEmpty()) {
            text.append("\nChưa có khu vực phù hợp. Liên hệ quản trị viên.");
        }
        if (zones.size() > 10) {
            keys.add(List.of(key("Trang sau", binding.generation(), zones.get(9).zoneId(), 0, 5)));
        }
        if (after > 0) {
            keys.add(List.of(key("Về trang đầu", binding.generation(), 0, 0, 5)));
        }
        return new BotReply(Long.toString(chat), text.toString(), Map.of("inline_keyboard", keys));
    }

    private static Map<String, String> key(String text, long generation, long zone, long version, int action) {
        return Map.of("text", text, "callback_data", NotificationInput.callback(generation, zone, version, action));
    }

    private static BotReply reply(long chat, String text) {
        return new BotReply(Long.toString(chat), text, null);
    }

    private static long number(JsonNode node, boolean zero) {
        if (!node.isIntegralNumber()) {
            throw NotificationFailure.invalid();
        }
        return NotificationInput.decimal(node.asString(), zero);
    }
}
