package ctu.project.duricare.notification;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.notification.config.NotificationProperties;
import ctu.project.duricare.notification.dto.DeliveryAttempt;
import ctu.project.duricare.notification.dto.NotificationDtos.LinkCreated;
import ctu.project.duricare.notification.dto.NotificationInput;
import ctu.project.duricare.notification.dto.NotificationModels.TelegramResult;
import ctu.project.duricare.notification.dto.ZoneNotification;
import ctu.project.duricare.notification.exception.NotificationFailure;
import ctu.project.duricare.notification.repository.NotificationDeliveryRepository;
import ctu.project.duricare.notification.repository.NotificationRepository;
import ctu.project.duricare.notification.service.NotificationAccess;
import ctu.project.duricare.notification.service.NotificationBotService;
import ctu.project.duricare.notification.service.NotificationPolicy;
import ctu.project.duricare.notification.service.NotificationService;
import ctu.project.duricare.testing.TestDatabaseGuard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class NotificationPostgresTest extends NotificationDatabaseFixture {
    @Test
    void startAloneCannotSubscribeOrReadZoneNames() {
        var link = candidate(1002);
        assertThat(service.intent(link.intentId()).status()).isEqualTo("CANDIDATE");
        assertThat(bot.receive(message(1002, "/zones", ++update)).text()).doesNotContain("TEST-A");
        assertThatThrownBy(() -> service.subscribe(101, 0, true, false)).hasMessage("NF_LINK_REQUIRED");
        assertThat(service.confirm(link.intentId(), 1, 0).status()).isEqualTo("ACTIVE");
        assertThat(bot.receive(message(1002, "/zones", ++update)).text()).contains("TEST-A").doesNotContain("TEST-B");
    }

    @Test
    void candidateChallengeIsHashedAndLinkReplacementRevokesPrevious() {
        var first = service.createLink();
        var second = service.createLink();
        assertThat(service.intent(first.intentId()).status()).isEqualTo("REVOKED");
        assertThat(service.intent(second.intentId()).status()).isEqualTo("ISSUED");
        assertThat(jdbc.queryForObject("SELECT octet_length(token_hash) FROM "
                + store.table("notification_telegram_link_intent") + " WHERE id=?", Integer.class, second.intentId()))
                .isEqualTo(32);
        assertThat(second.toString()).doesNotContain("t.me/", "dc_");
    }

    @Test
    void expiredCandidateCannotBeConfirmed() {
        var link = candidate(1002);
        jdbc.update("UPDATE " + store.table("notification_telegram_link_intent") + " SET expires_at=? WHERE id=?",
                Timestamp.from(NOW.minusSeconds(1)), link.intentId());
        assertThat(service.intent(link.intentId()).status()).isEqualTo("EXPIRED");
        assertThatThrownBy(() -> service.confirm(link.intentId(), 1, 0)).hasMessage("NF_LINK_EXPIRED");
    }

    @Test
    void confirmationReplayIsSafeAndUniquePrivateIdentityPreventsTakeover() {
        var link = candidate(1002);
        var first = service.confirm(link.intentId(), 1, 0);
        assertThat(service.confirm(link.intentId(), 1, 0)).isEqualTo(first);
        admin();
        var second = candidate(1002);
        assertThatThrownBy(() -> service.confirm(second.intentId(), 1, 0)).hasMessage("NF_LINK_CONFLICT");
        owner();
        assertThat(service.state().status()).isEqualTo("ACTIVE");
        assertThat(service.state().bindingVersion()).isEqualTo("1");
    }

    @Test
    void currentDisabledAccountAndChangedEpochAreEnforced() {
        link(1002);
        sql("UPDATE app_user SET owner_auth_version=1 WHERE id=2");
        assertThat(service.state().status()).isEqualTo("RELINK_REQUIRED");
        assertThatThrownBy(() -> service.subscribe(101, 0, true, false)).hasMessage("NF_LINK_REQUIRED");
        sql("UPDATE app_user SET enabled=false WHERE id=2");
        assertThatThrownBy(service::state).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void ownerCannotSelectOtherFarmAndEmailDoesNotAuthorizeBot() {
        link(1002);
        assertThatThrownBy(() -> service.subscribe(102, 0, true, true)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.subscriptions(20L, 0, 20)).isInstanceOf(ForbiddenException.class);
        assertThat(bot.receive(message(7000, "owner-a@test.invalid TEST-A", ++update)).text()).doesNotContain("TEST-A");
        assertThat(count("notification_zone_subscription")).isZero();
    }

    @Test
    void independentTypesVersionsAndUnknownWriteReadback() {
        link(1002);
        var first = service.subscribe(101, 0, true, false);
        assertThat(first.version()).isEqualTo("1");
        assertThatThrownBy(() -> service.subscribe(101, 0, false, true)).hasMessage("NF_VERSION_CONFLICT");
        var read = service.subscriptions(null, 0, 20).items().get(0);
        assertThat(read.hardAlerts()).isTrue();
        assertThat(read.agenticAlerts()).isFalse();
        assertThat(service.subscribe(101, 1, false, true).version()).isEqualTo("2");
    }

    @Test
    void webhookReplayDoesNotApplyActionTwiceAndRejectsChangedBody() {
        link(1002);
        String action = NotificationInput.callback(1, 101, 0, 0);
        byte[] first = callback(1002, action, ++update);
        bot.receive(first);
        assertThat(bot.receive(first)).isNull();
        assertThat(service.subscriptions(null, 0, 20).items().get(0).version()).isEqualTo("1");
        assertThatThrownBy(() -> bot.receive(message(1002, "/help", update))).hasMessage("NF_VERSION_CONFLICT");
    }

    @Test
    void forgedOutOfFarmAndStaleButtonsCannotModifySubscriptions() {
        link(1002);
        bot.receive(callback(1002, NotificationInput.callback(1, 102, 0, 0), ++update));
        assertThat(count("notification_zone_subscription")).isZero();
        bot.receive(callback(1002, NotificationInput.callback(99, 101, 0, 0), ++update));
        assertThat(count("notification_zone_subscription")).isZero();
    }

    @Test
    void outOfOrderTelegramUpdatesAreNotDiscarded() {
        link(1002);
        bot.receive(message(1002, "/help", 100));
        bot.receive(callback(1002, NotificationInput.callback(1, 101, 0, 0), 99));
        assertThat(service.subscriptions(null, 0, 20).items().get(0).hardAlerts()).isTrue();
    }

    @Test
    void groupStartNeverCreatesCandidate() {
        var link = service.createLink();
        String command = "/start " + link.deepLink().substring(link.deepLink().indexOf("dc_"));
        String text = new String(message(1002, command, ++update), StandardCharsets.UTF_8).replace("\"private\"",
                "\"group\"");
        assertThat(bot.receive(text.getBytes(StandardCharsets.UTF_8))).isNull();
        assertThat(service.intent(link.intentId()).status()).isEqualTo("ISSUED");
    }

    @Test
    void subscriptionsAreExplicitAndNoOldAlertBackfillOccurs() {
        subscribe();
        assertThat(service.subscriptions(null, 0, 20).items()).hasSize(1);
        var event = alert(201, "HARD");
        jdbc.update("UPDATE " + store.table("alert") + " SET created_at=? WHERE id=201",
                Timestamp.from(NOW.minusSeconds(1)));
        tx.executeWithoutResult(t -> deliveries.enqueue(event, false, "", NOW));
        assertThat(count("notification_delivery")).isZero();
    }

    @Test
    void correctRecipientKindAndAtomicRollback() {
        subscribe();
        var event = alert(201, "HARD");
        tx.executeWithoutResult(t -> {
            deliveries.enqueue(event, false, "", NOW);
            t.setRollbackOnly();
        });
        assertThat(count("notification_delivery")).isZero();
        tx.executeWithoutResult(t -> deliveries.enqueue(event, false, "", NOW));
        tx.executeWithoutResult(t -> deliveries.enqueue(event, false, "", NOW));
        assertThat(count("notification_delivery")).isEqualTo(1);
        var agentic = alert(202, "AGENTIC");
        tx.executeWithoutResult(t -> deliveries.enqueue(agentic, false, "", NOW));
        assertThat(count("notification_delivery")).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"unsubscribe", "disable", "epoch", "unlink", "farm-move", "resolve"})
    void queuedDeliveryRechecksCurrentAuthorization(String mutation) {
        subscribe();
        var event = alert(201, "HARD");
        tx.executeWithoutResult(t -> deliveries.enqueue(event, false, "", NOW));
        switch (mutation) {
            case "unsubscribe" -> service.subscribe(101, 1, false, false);
            case "disable" -> sql("UPDATE app_user SET enabled=false WHERE id=2");
            case "epoch" -> sql("UPDATE app_user SET owner_auth_version=1 WHERE id=2");
            case "unlink" -> service.disconnect(1);
            case "farm-move" -> sql("UPDATE zone SET farm_id=20 WHERE id=101");
            case "resolve" -> sql("UPDATE alert SET resolved=true WHERE id=201");
            default -> throw new IllegalArgumentException();
        }
        var job = tx.execute(t -> deliveries.claim(NOW.plusSeconds(2), false, ""));
        assertThat(job).isNull();
        assertThat(jdbc.queryForObject("SELECT state FROM " + store.table("notification_delivery"), String.class))
                .isEqualTo("SUPPRESSED");
    }

    @Test
    void onlyAcknowledgedDeliveryIsSentAndUnknownNeverRequeued() {
        subscribe();
        var event = alert(201, "HARD");
        tx.executeWithoutResult(t -> deliveries.enqueue(event, false, "", NOW));
        var first = tx.execute(t -> deliveries.claim(NOW.plusSeconds(2), false, ""));
        assertThat(first.target().chatId()).isEqualTo("1002");
        tx.executeWithoutResult(t -> deliveries.complete(first.delivery(),
                new TelegramResult("UNKNOWN", null, null, "DELIVERY_OUTCOME_UNKNOWN"), NOW.plusSeconds(3)));
        assertThat(tx.<DeliveryAttempt>execute(t -> deliveries.claim(NOW.plusSeconds(100), false, ""))).isNull();
        assertThat(jdbc.queryForObject("SELECT attempts FROM " + store.table("notification_delivery"), Integer.class))
                .isEqualTo(1);
    }

    @Test
    void expiredHttpReservationIsUnknownAndStaleWorkerCannotOverwriteIt() {
        subscribe();
        var event = alert(201, "HARD");
        tx.executeWithoutResult(t -> deliveries.enqueue(event, false, "", NOW));
        var first = tx.execute(t -> deliveries.claim(NOW.plusSeconds(2), false, ""));
        assertThat(tx.<DeliveryAttempt>execute(t -> deliveries.claim(NOW.plusSeconds(40), false, ""))).isNull();
        tx.executeWithoutResult(t -> deliveries.complete(first.delivery(), new TelegramResult("SENT", 88L, null, null),
                NOW.plusSeconds(41)));
        assertThat(jdbc.queryForObject("SELECT state FROM " + store.table("notification_delivery"), String.class))
                .isEqualTo("UNKNOWN");
    }

    @Test
    void threeExplicitRateLimitAttemptsAreBounded() {
        subscribe();
        var event = alert(201, "HARD");
        tx.executeWithoutResult(t -> deliveries.enqueue(event, false, "", NOW));
        for (int i = 0; i < 3; i++) {
            Instant now = NOW.plusSeconds(2 + i * 10L);
            var job = tx.execute(t -> deliveries.claim(now, false, ""));
            tx.executeWithoutResult(t -> deliveries.complete(job.delivery(),
                    new TelegramResult("PENDING", null, 5, "RATE_LIMITED"), now));
        }
        assertThat(jdbc.queryForObject("SELECT state FROM " + store.table("notification_delivery"), String.class))
                .isEqualTo("FAILED");
        assertThat(tx.<DeliveryAttempt>execute(t -> deliveries.claim(NOW.plusSeconds(100), false, ""))).isNull();
    }

    @Test
    void blockedChatPreventsLaterPendingJobs() {
        subscribe();
        var first = alert(201, "HARD");
        var second = alert(202, "HARD");
        tx.executeWithoutResult(t -> {
            deliveries.enqueue(first, false, "", NOW);
            deliveries.enqueue(second, false, "", NOW);
        });
        var job = tx.execute(t -> deliveries.claim(NOW.plusSeconds(2), false, ""));
        tx.executeWithoutResult(t -> deliveries.complete(job.delivery(),
                new TelegramResult("FAILED", null, null, "BOT_BLOCKED"), NOW.plusSeconds(3)));
        assertThat(service.state().status()).isEqualTo("BLOCKED");
        assertThat(tx.<DeliveryAttempt>execute(t -> deliveries.claim(NOW.plusSeconds(4), false, ""))).isNull();
    }

    @Test
    void disconnectDisablesSubscriptionsAndStaleStopButtonsDoNotAffectRelink() {
        subscribe();
        String stop = NotificationInput.callback(1, 0, 0, 4);
        bot.receive(callback(1002, stop, ++update));
        assertThat(service.state().status()).isEqualTo("UNLINKED");
        assertThat(service.subscriptions(null, 0, 20).items().get(0).hardAlerts()).isFalse();
        link(1002);
        bot.receive(callback(1002, stop, ++update));
        assertThat(service.state().status()).isEqualTo("ACTIVE");
    }

    @Test
    void concurrentClaimReservesAtMostOneHttpAttempt() throws Exception {
        subscribe();
        var event = alert(201, "HARD");
        tx.executeWithoutResult(t -> deliveries.enqueue(event, false, "", NOW));
        var left = CompletableFuture
                .supplyAsync(() -> tx.execute(t -> deliveries.claim(NOW.plusSeconds(2), false, "")));
        var right = CompletableFuture
                .supplyAsync(() -> tx.execute(t -> deliveries.claim(NOW.plusSeconds(2), false, "")));
        var a = left.get(5, TimeUnit.SECONDS);
        var b = right.get(5, TimeUnit.SECONDS);
        assertThat(Arrays.asList(a, b).stream().filter(v -> v != null).count()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT attempts FROM " + store.table("notification_delivery"), Integer.class))
                .isEqualTo(1);
    }

    @Test
    void zoneRenameKeepsSubscriptionAndDeletesDoNotBlockParentCleanup() {
        subscribe();
        sql("UPDATE zone SET code='TEST-A-RENAMED' WHERE id=101");
        assertThat(service.subscriptions(null, 0, 20).items().get(0).zoneCode()).isEqualTo("TEST-A-RENAMED");
        var event = alert(201, "HARD");
        tx.executeWithoutResult(t -> deliveries.enqueue(event, false, "", NOW));
        sql("DELETE FROM alert WHERE id=201");
        assertThat(count("notification_delivery")).isZero();
        sql("DELETE FROM zone WHERE id=101");
        assertThat(count("notification_zone_subscription")).isZero();
    }

    @Test
    void readinessRejectsMissingRequiredIndex() {
        sql("DROP INDEX nf_binding_chat");
        assertThatThrownBy(store::requireSchema).hasMessage("NF_SCHEMA_NOT_READY");
    }

    @Test
    void concurrentStartHasOneCandidateWithoutSilentReplacement() throws Exception {
        var issued = service.createLink();
        String command = "/start " + issued.deepLink().substring(issued.deepLink().indexOf("dc_"));
        var first = CompletableFuture.runAsync(() -> bot.receive(message(1002, command, 901)));
        var second = CompletableFuture.runAsync(() -> bot.receive(message(1003, command, 902)));
        first.get(5, TimeUnit.SECONDS);
        second.get(5, TimeUnit.SECONDS);
        var intent = store.intent(issued.intentId(), 2, false);
        assertThat(intent.version()).isEqualTo(1);
        assertThat(intent.chatId()).isIn(1002L, 1003L);
        assertThat(service.state().status()).isEqualTo("PENDING");
        assertThat(count("notification_zone_subscription")).isZero();
    }

    @Test
    void activeAdminSubscribesExplicitlyWithoutImplicitAllZoneGrant() {
        admin();
        link(1001);
        assertThat(service.subscriptions(null, 0, 20).items()).isEmpty();
        service.subscribe(101, 0, false, true);
        assertThat(service.subscriptions(null, 0, 20).items()).hasSize(1);
        var event = alert(201, "AGENTIC");
        tx.executeWithoutResult(t -> deliveries.enqueue(event, false, "", NOW));
        assertThat(count("notification_delivery")).isEqualTo(1);
        var job = tx.execute(t -> deliveries.claim(NOW.plusSeconds(2), false, ""));
        assertThat(job.target().chatId()).isEqualTo("1001");
        assertThat(job.delivery().kind()).isEqualTo("AGENTIC");
    }

    @Test
    void explicitAdminCopyIsSeparateAndDoesNotDuplicatePrivateDestination() {
        subscribe();
        var event = alert(201, "HARD");
        tx.executeWithoutResult(t -> deliveries.enqueue(event, true, "1002", NOW));
        assertThat(count("notification_delivery")).isEqualTo(1);
        var second = alert(202, "HARD");
        tx.executeWithoutResult(t -> deliveries.enqueue(second, true, "-100999", NOW));
        assertThat(count("notification_delivery")).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM " + store.table("notification_delivery")
                + " WHERE destination_key='LEGACY_ADMIN'", Long.class)).isEqualTo(1);
    }

    @Test
    void noRecipientDoesNotFallBackToLegacyDestination() {
        var event = alert(201, "HARD");
        tx.executeWithoutResult(t -> deliveries.enqueue(event, false, "-100999", NOW));
        assertThat(count("notification_delivery")).isZero();
        assertThat(count("alert")).isEqualTo(1);
    }

    @Test
    void declaredNullAndLeaseConstraintsRejectInvalidRows() {
        assertThatThrownBy(() -> sql("INSERT INTO notification_telegram_binding"
                + "(app_user_id,status,generation,owner_auth_epoch,updated_at) VALUES(2,'ACTIVE',1,0,now())"))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        subscribe();
        var event = alert(201, "HARD");
        tx.executeWithoutResult(t -> deliveries.enqueue(event, false, "", NOW));
        assertThatThrownBy(() -> sql("UPDATE notification_delivery SET state='ATTEMPTING'"))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    @Test
    void schemaReadinessRejectsAlteredVersionType() {
        sql("ALTER TABLE notification_zone_subscription ALTER COLUMN version TYPE integer");
        assertThatThrownBy(store::requireSchema).hasMessage("NF_SCHEMA_NOT_READY");
    }

    @Test
    void migrationRefusesWithoutExplicitSessionApproval() throws Exception {
        String ddl = java.nio.file.Files.readString(java.nio.file.Path.of("tools/sql/notification-zone-expand.sql"));
        try (var connection = jdbc.getDataSource().getConnection(); var statement = connection.createStatement()) {
            statement.execute("SET search_path TO " + schema);
            assertThatThrownBy(() -> statement.execute(ddl)).hasMessageContaining("NF_EXPLICIT_EXPANSION_REQUIRED");
            statement.execute("ROLLBACK");
        }
        assertThat(count("notification_telegram_binding")).isZero();
    }

    @Test
    void noEmailOrZoneCodeCanEstablishBotIdentity() {
        var reply = bot.receive(message(1009, "owner-a@test.invalid TEST-A", ++update));
        assertThat(reply.text()).doesNotContain("TEST-A");
        assertThat(count("notification_telegram_binding")).isZero();
        assertThat(count("notification_zone_subscription")).isZero();
    }
}
