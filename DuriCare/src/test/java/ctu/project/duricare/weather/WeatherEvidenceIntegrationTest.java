package ctu.project.duricare.weather;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.weather.exception.WeatherFailure;

import static ctu.project.duricare.weather.dto.WeatherRequests.EvidenceReceipt;
import static ctu.project.duricare.weather.dto.WeatherRequests.EvidenceRequest;
import static ctu.project.duricare.weather.dto.WeatherRequests.SummaryRequest;
import static ctu.project.duricare.weather.dto.WeatherTypes.Kind;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@IsolatedDatabaseTest
class WeatherEvidenceIntegrationTest {
    WeatherQueryIntegrationTest harness;
    WeatherTestDatabase f;
    @BeforeEach
    void setup() throws Exception {
        harness = new WeatherQueryIntegrationTest();
        harness.setup();
        f = harness.f;
        f.admin("SET ROLE test_wx_owner;CREATE TABLE @.zone(id bigint PRIMARY KEY,farm_id bigint);CREATE TABLE @.alert(id bigint PRIMARY KEY,zone_id bigint,message text,knowledge_evidence jsonb);CREATE TABLE @.agent_conversation(id uuid PRIMARY KEY,user_id bigint);CREATE TABLE @.agent_message(id bigint PRIMARY KEY,conversation_id uuid,role text,knowledge_evidence jsonb);GRANT SELECT,INSERT,UPDATE,DELETE ON @.zone,@.alert,@.agent_conversation,@.agent_message TO test_wx_runtime;RESET ROLE;");
        f.db.jdbc.update("INSERT INTO " + f.schema + ".zone VALUES(1,?)", harness.location.farmId());
    }
    EvidenceReceipt receipt() {
        return harness.service.evidence(harness.location.farmId(), UUID.randomUUID(), new EvidenceRequest(
                List.of(new SummaryRequest("PAST", 24, Kind.HISTORICAL_FORECAST, null)), null, null));
    }
    @Test
    void receiptUseAndConsumerRowCommitOrRollbackTogether() {
        var tx = new TransactionTemplate(new JdbcTransactionManager(f.runtime));
        try (var scope = harness.owner()) {
            var receipt = receipt();
            tx.executeWithoutResult(s -> {
                f.db.jdbc.update("INSERT INTO " + f.schema
                        + ".alert VALUES(1,1,'TEST alert','{\"gate\":\"UNCHANGED\"}'::jsonb)");
                harness.service.linkReceipt(receipt.receiptId(), "ALERT", "1");
            });
            assertEquals(1,
                    f.db.jdbc.queryForObject("SELECT count(*) FROM " + f.schema + ".wx_evidence_use", Integer.class));
            assertEquals("UNCHANGED", f.db.jdbc.queryForObject(
                    "SELECT knowledge_evidence->>'gate' FROM " + f.schema + ".alert WHERE id=1", String.class));
            var second = receipt();
            assertThrows(IllegalStateException.class, () -> tx.executeWithoutResult(s -> {
                f.db.jdbc.update("INSERT INTO " + f.schema + ".alert VALUES(2,1,'TEST rollback',NULL)");
                harness.service.linkReceipt(second.receiptId(), "ALERT", "2");
                throw new IllegalStateException("TEST consumer failure after receipt-use insert");
            }));
            assertEquals(0,
                    f.db.jdbc.queryForObject("SELECT count(*) FROM " + f.schema + ".alert WHERE id=2", Integer.class));
            assertEquals(1,
                    f.db.jdbc.queryForObject("SELECT count(*) FROM " + f.schema + ".wx_evidence_use", Integer.class));
            assertEquals(second, harness.service.receipt(harness.location.farmId(), second.receiptId()));
            assertThrows(IllegalStateException.class,
                    () -> harness.service.linkReceipt(receipt.receiptId(), "ALERT", "1"));
        }
    }
    @Test
    void foreignAlertRoutingAndReassignedLocationCannotReceiveOldEvidence() {
        var tx = new TransactionTemplate(new JdbcTransactionManager(f.runtime));
        try (var scope = harness.owner()) {
            var receipt = receipt();
            long other = f.farm();
            f.db.jdbc.update("INSERT INTO " + f.schema + ".zone VALUES(2,?)", other);
            assertThrows(WeatherFailure.class, () -> tx.executeWithoutResult(s -> {
                f.db.jdbc.update("INSERT INTO " + f.schema + ".alert VALUES(3,2,'TEST wrong farm',NULL)");
                harness.service.linkReceipt(receipt.receiptId(), "ALERT", "3");
            }));
            assertEquals(0, f.db.jdbc.queryForObject("SELECT count(*) FROM " + f.schema + ".alert", Integer.class));
            f.db.jdbc.update("UPDATE " + f.schema + ".farm SET latitude=11 WHERE id=?", harness.location.farmId());
            assertThrows(WeatherFailure.class, () -> tx.executeWithoutResult(s -> {
                f.db.jdbc.update("INSERT INTO " + f.schema + ".alert VALUES(4,1,'TEST old location',NULL)");
                harness.service.linkReceipt(receipt.receiptId(), "ALERT", "4");
            }));
            assertEquals(0,
                    f.db.jdbc.queryForObject("SELECT count(*) FROM " + f.schema + ".wx_evidence_use", Integer.class));
        }
    }
    @Test
    void chatMessageOwnershipAndAssistantRoleAreRevalidated() {
        var tx = new TransactionTemplate(new JdbcTransactionManager(f.runtime));
        UUID conversation = UUID.randomUUID();
        f.db.jdbc.update("INSERT INTO " + f.schema + ".agent_conversation VALUES(?,101)", conversation);
        try (var scope = harness.owner()) {
            var receipt = receipt();
            tx.executeWithoutResult(s -> {
                f.db.jdbc.update(
                        "INSERT INTO " + f.schema
                                + ".agent_message VALUES(1,?,'ASSISTANT','{\"knowledge\":\"kept\"}'::jsonb)",
                        conversation);
                harness.service.linkReceipt(receipt.receiptId(), "CHAT_MESSAGE", "1");
            });
            assertEquals(1,
                    f.db.jdbc.queryForObject("SELECT count(*) FROM " + f.schema + ".wx_evidence_use", Integer.class));
            assertThrows(WeatherFailure.class, () -> tx.executeWithoutResult(s -> {
                f.db.jdbc.update("INSERT INTO " + f.schema + ".agent_message VALUES(2,?,'USER',NULL)", conversation);
                harness.service.linkReceipt(receipt.receiptId(), "CHAT_MESSAGE", "2");
            }));
            assertEquals("kept",
                    f.db.jdbc.queryForObject(
                            "SELECT knowledge_evidence->>'knowledge' FROM " + f.schema + ".agent_message WHERE id=1",
                            String.class));
        }
    }
}
