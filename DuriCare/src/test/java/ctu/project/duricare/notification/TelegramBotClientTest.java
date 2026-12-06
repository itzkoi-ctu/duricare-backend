package ctu.project.duricare.notification;

import java.net.SocketTimeoutException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;

import ctu.project.duricare.notification.client.TelegramBotClient;
import ctu.project.duricare.notification.dto.BotReply;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class TelegramBotClientTest {
    private TelegramBotClient client;
    private MockRestServiceServer server;
    private static final String URL = "https://api.telegram.org/botTEST_NOT_A_TOKEN/sendMessage";
    private final BotReply reply = new BotReply("1002", "TEST-DuriCare", null);

    @BeforeEach
    void prepare() {
        client = new TelegramBotClient("TEST_NOT_A_TOKEN");
        server = MockRestServiceServer.bindTo(client.transport()).build();
    }

    @Test
    void recordsSentOnlyAfterProviderAcknowledgment() {
        server.expect(once(), requestTo(URL))
                .andExpect(content().json("{\"chat_id\":\"1002\",\"text\":\"TEST-DuriCare\"}"))
                .andRespond(withSuccess("{\"ok\":true,\"result\":{\"message_id\":42}}", MediaType.APPLICATION_JSON));
        var result = client.send(reply);
        assertThat(result.state()).isEqualTo("SENT");
        assertThat(result.messageId()).isEqualTo(42);
        server.verify();
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"ok\":false}", "{\"ok\":true,\"result\":{}}", "not-json"})
    void unknownAcknowledgmentNeverRetriesOrClaimsFailure(String body) {
        server.expect(once(), requestTo(URL)).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
        assertThat(client.send(reply).state()).isEqualTo("UNKNOWN");
        server.verify();
    }

    @Test
    void timeoutRemainsUnknownAndDoesNotLeakRawError() {
        server.expect(once(), requestTo(URL)).andRespond(withException(new SocketTimeoutException(URL)));
        var result = client.send(reply);
        assertThat(result.state()).isEqualTo("UNKNOWN");
        assertThat(result.toString()).doesNotContain(URL, "TEST_NOT_A_TOKEN");
        server.verify();
    }

    @Test
    void explicitRateLimitReturnsRetryScheduleWithoutCallingAgain() {
        server.expect(once(), requestTo(URL)).andRespond(
                withStatus(HttpStatus.TOO_MANY_REQUESTS).body("{\"ok\":false,\"parameters\":{\"retry_after\":9}}"));
        var result = client.send(reply);
        assertThat(result.state()).isEqualTo("PENDING");
        assertThat(result.retryAfter()).isEqualTo(9);
        server.verify();
    }

    @Test
    void blockedChatIsDefinitiveAndServerErrorIsAmbiguous() {
        server.expect(once(), requestTo(URL))
                .andRespond(withStatus(HttpStatus.FORBIDDEN).body("{\"ok\":false,\"error_code\":403}"));
        assertThat(client.send(reply).code()).isEqualTo("BOT_BLOCKED");
        server.verify();
        server.reset();
        server.expect(once(), requestTo(URL)).andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));
        assertThat(client.send(reply).state()).isEqualTo("UNKNOWN");
        server.verify();
    }

    @Test
    void genericForbiddenDoesNotInvalidateBinding() {
        server.expect(once(), requestTo(URL)).andRespond(withStatus(HttpStatus.FORBIDDEN).body("proxy-denied"));
        assertThat(client.send(reply).state()).isEqualTo("UNKNOWN");
        server.verify();
    }

    @Test
    void callbackAcknowledgmentIsSeparateAndDoesNotRetry() {
        server.expect(once(), requestTo("https://api.telegram.org/botTEST_NOT_A_TOKEN/answerCallbackQuery"))
                .andExpect(content().json("{\"callback_query_id\":\"TEST\"}"))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));
        client.acknowledgeCallback("TEST");
        server.verify();
    }

    @Test
    void boundedTextDoesNotSplitSupplementaryCharacters() {
        String value = "🌱".repeat(4100);
        String result = TelegramBotClient.bounded(value);
        assertThat(result.codePointCount(0, result.length())).isEqualTo(4096);
        assertThat(result).endsWith("🌱");
    }
}
