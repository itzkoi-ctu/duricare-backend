package ctu.project.duricare.notification.client;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.notification.dto.BotReply;
import ctu.project.duricare.notification.dto.NotificationModels.TelegramResult;

/** No retries, logs containing URLs, transaction management or recipient authorization here. */
public class TelegramBotClient {
    private final RestTemplate rest;
    private final String endpoint;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    public TelegramBotClient(String token) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(10000);
        this.rest = new RestTemplate(factory);
        this.endpoint = "https://api.telegram.org/bot" + token + "/sendMessage";
    }

    /** Allows an existing Spring fake HTTP server to bind to the actual transport in tests. */
    public RestTemplate transport() {
        return rest;
    }

    public TelegramResult send(BotReply reply) {
        var body = new LinkedHashMap<String, Object>();
        body.put("chat_id", reply.chatId());
        body.put("text", bounded(reply.text()));
        if (reply.keyboard() != null) {
            body.put("reply_markup", reply.keyboard());
        }
        try {
            var response = rest.postForEntity(endpoint, body, String.class);
            var json = JSON.readTree(response.getBody());
            if (json != null && json.path("ok").isBoolean() && json.path("ok").asBoolean()
                    && json.path("result").path("message_id").isIntegralNumber()) {
                long messageId = json.path("result").path("message_id").asLong();
                if (messageId > 0) {
                    return new TelegramResult("SENT", messageId, null, null);
                }
            }
            return unknown();
        } catch (RestClientResponseException response) {
            int status = response.getStatusCode().value();
            if (status == 403) {
                try {
                    var error = JSON.readTree(response.getResponseBodyAsString());
                    if (error.path("ok").isBoolean() && !error.path("ok").asBoolean()
                            && error.path("error_code").isIntegralNumber()
                            && error.path("error_code").asLong() == 403) {
                        return new TelegramResult("FAILED", null, null, "BOT_BLOCKED");
                    }
                } catch (Exception ignored) {
                }
                return unknown();
            }
            if (status == 400) {
                return new TelegramResult("FAILED", null, null, "PROVIDER_REJECTED");
            }
            if (status == 429) {
                try {
                    var retry = JSON.readTree(response.getResponseBodyAsString()).path("parameters")
                            .path("retry_after");
                    if (retry.isIntegralNumber() && retry.asLong() > 0 && retry.asLong() <= 86400) {
                        return new TelegramResult("PENDING", null, (int) retry.asLong(), "RATE_LIMITED");
                    }
                } catch (Exception ignored) {
                }
            }
            return unknown();
        } catch (Exception failure) {
            return unknown();
        }
    }

    /** Best-effort UI acknowledgment only; never changes a delivery receipt or retries. */
    public void acknowledgeCallback(String id) {
        if (id == null || id.isBlank() || id.length() > 256) {
            return;
        }
        try {
            rest.postForEntity(endpoint.substring(0, endpoint.lastIndexOf('/') + 1) + "answerCallbackQuery",
                    Map.of("callback_query_id", id), String.class);
        } catch (Exception ignored) {
        }
    }

    private static TelegramResult unknown() {
        return new TelegramResult("UNKNOWN", null, null, "DELIVERY_OUTCOME_UNKNOWN");
    }

    public static String bounded(String value) {
        if (value == null || value.isBlank()) {
            return "DuriCare";
        }
        int points = value.codePointCount(0, value.length());
        return points <= 4096 ? value : value.substring(0, value.offsetByCodePoints(0, 4096));
    }
}
