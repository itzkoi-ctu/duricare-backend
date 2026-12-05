package ctu.project.duricare.notification;

import java.net.SocketTimeoutException;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import ctu.project.duricare.notification.client.TelegramNotificationSender;
import ctu.project.duricare.notification.service.NotificationSender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class TelegramNotificationSenderTest {
    private static final String URL = "https://api.telegram.org/botTEST_NOT_A_TOKEN/sendMessage";
    private TelegramNotificationSender sender;
    private MockRestServiceServer server;

    @BeforeEach
    void prepare() {
        sender = new TelegramNotificationSender();
        ReflectionTestUtils.setField(sender, "botToken", "TEST_NOT_A_TOKEN");
        ReflectionTestUtils.setField(sender, "chatId", "TEST_CHAT");
        var rest = (RestTemplate) ReflectionTestUtils.getField(sender, "restTemplate");
        server = MockRestServiceServer.bindTo(rest).build();
    }

    @Test
    void sendsExactlyOneRequestWithExistingPayload() {
        server.expect(once(), requestTo(URL)).andExpect(method(HttpMethod.POST))
                .andExpect(content().json("{\"chat_id\":\"TEST_CHAT\",\"text\":\"TEST-message\"}"))
                .andRespond(withSuccess("{\"ok\":true,\"result\":{\"message_id\":12}}", MediaType.APPLICATION_JSON));
        sender.send("TEST-message");
        server.verify();
    }

    @Test
    void unacknowledgedResponseDoesNotThrowOrRetry() {
        server.expect(once(), requestTo(URL)).andRespond(withSuccess("{\"ok\":false}", MediaType.APPLICATION_JSON));
        assertThatCode(() -> sender.send("TEST")).doesNotThrowAnyException();
        server.verify();
    }

    @Test
    void serverFailureDoesNotEscapeOrRetry() {
        server.expect(once(), requestTo(URL)).andRespond(withServerError());
        assertThatCode(() -> sender.send("TEST")).doesNotThrowAnyException();
        server.verify();
    }

    @Test
    void transportFailureDoesNotEscapeOrRetry() {
        server.expect(once(), requestTo(URL)).andRespond(withException(new SocketTimeoutException("TEST")));
        assertThatCode(() -> sender.send("TEST")).doesNotThrowAnyException();
        server.verify();
    }

    @Test
    void componentScanKeepsOneSenderBeanAndPropertyBinding() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().getPropertySources()
                    .addFirst(new MapPropertySource("test", Map.of("notification.telegram.bot-token",
                            "TEST_NOT_A_TOKEN", "notification.telegram.chat-id", "TEST_CHAT")));
            context.scan("ctu.project.duricare.notification");
            context.refresh();
            assertThat(context.getBeansOfType(NotificationSender.class)).hasSize(1);
            var bean = context.getBean(TelegramNotificationSender.class);
            assertThat(context.getBean("telegramNotificationSender")).isSameAs(bean);
            assertThat(ReflectionTestUtils.getField(bean, "botToken")).isEqualTo("TEST_NOT_A_TOKEN");
            assertThat(ReflectionTestUtils.getField(bean, "chatId")).isEqualTo("TEST_CHAT");
        }
    }
}
