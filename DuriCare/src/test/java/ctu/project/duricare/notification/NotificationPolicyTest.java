package ctu.project.duricare.notification;

import org.junit.jupiter.api.Test;

import ctu.project.duricare.notification.config.NotificationProperties;
import ctu.project.duricare.notification.exception.NotificationFailure;
import ctu.project.duricare.notification.repository.NotificationRepository;
import ctu.project.duricare.notification.service.NotificationPolicy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class NotificationPolicyTest {
    @Test
    void disabledLaneDoesNotReadNewSchema() {
        var repository = mock(NotificationRepository.class);
        var policy = new NotificationPolicy(new NotificationProperties(false, false, "", ""), repository);
        policy.initialize();
        verifyNoInteractions(repository);
        assertThatThrownBy(policy::requireReady).isInstanceOf(NotificationFailure.class).hasMessage("NF_DISABLED");
    }

    @Test
    void authenticatedWebhookDoesNotTrustBearerOrBlankSecret() {
        var repository = mock(NotificationRepository.class);
        String secret = "TEST_ONLY_WEBHOOK_SECRET_1234567890";
        var properties = new NotificationProperties(true, false, "TEST_bot", secret);
        var policy = new NotificationPolicy(properties, repository);
        assertThatThrownBy(() -> policy.authenticateWebhook(null)).isInstanceOf(NotificationFailure.class);
        assertThatThrownBy(() -> policy.authenticateWebhook("wrong")).isInstanceOf(NotificationFailure.class);
        policy.authenticateWebhook(secret);
        verifyNoInteractions(repository);
        policy.initialize();
        verify(repository).requireSchema();
        policy.requireReady();
        assertThat(properties.toString()).doesNotContain(secret);
    }
}
