package ctu.project.duricare.knowledge.importing.config;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ctu.project.duricare.knowledge.importing.exception.ImportFailure;
import ctu.project.duricare.knowledge.importing.service.ImportJson;
import ctu.project.duricare.knowledge.importing.service.ImportPolicy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImportTopologyTest {
    @TempDir
    Path temp;
    private ImportProperties.Admission config() throws Exception {
        var p = new ImportProperties.Admission();
        p.setConnectionMode("DIRECT");
        p.setJdbcUrl("jdbc:postgresql://127.0.0.1:15439/TEST_IMPORT");
        p.setUsername("TEST_IMPORT_RUNTIME");
        p.setPassword("TEST_SYNTHETIC_NOT_A_REAL_SECRET");
        var proof = new ImportTopology(1L, "DIRECT", "TEST_CLUSTER", "TEST_IMPORT", "fixture",
                ImportPolicy.sha(p.getJdbcUrl()), ImportPolicy.sha(p.getUsername()), "2026-11-09T11:45:29Z",
                "TEST_OPERATOR", "TEST_FIXTURE_NOT_APPROVAL", "TEST_LOCAL_ONLY", "loopback-fixture");
        Path file = temp.resolve(UUID.randomUUID() + ".json");
        Files.write(file, ImportJson.bytes(proof));
        p.setTopologyFile(file.toString());
        p.setTopologySha256(ImportPolicy.sha(Files.readAllBytes(file)));
        return p;
    }
    @Test
    void directExplicitProofAndFixedDriverSettings() throws Exception {
        var c = config();
        var topology = ImportTopology.load(c, "fixture");
        var driver = topology.driverProperties(c);
        assertEquals("3", driver.getProperty("loginTimeout"));
        assertEquals("2", driver.getProperty("socketTimeout"));
        assertEquals("disable", driver.getProperty("sslmode"));
        assertTrue(driver.getProperty("options").contains("idle_session_timeout=5000"));
    }
    @Test
    void pooledOrUnknownNeverInferredFromSuccessfulConnection() throws Exception {
        for (String mode : List.of("TRANSACTION", "SESSION", "STATEMENT", "UNKNOWN", "direct", "")) {
            var c = config();
            c.setConnectionMode(mode);
            assertThrows(ImportFailure.class, () -> ImportTopology.load(c, "fixture"));
        }
    }
    @Test
    void noMainDatasourceDefault() {
        assertThrows(ImportFailure.class, () -> ImportTopology.load(new ImportProperties.Admission(), "fixture"));
    }
    @Test
    void proofTamperAndWrongRoleOrEndpoint() throws Exception {
        var c = config();
        Files.writeString(Path.of(c.getTopologyFile()), "{}");
        var tampered = c;
        assertThrows(ImportFailure.class, () -> ImportTopology.load(tampered, "fixture"));
        c = config();
        c.setUsername("DIFFERENT_ROLE");
        var role = c;
        assertThrows(ImportFailure.class, () -> ImportTopology.load(role, "fixture"));
        c = config();
        c.setJdbcUrl("jdbc:postgresql://127.0.0.1:15440/TEST_IMPORT");
        var endpoint = c;
        assertThrows(ImportFailure.class, () -> ImportTopology.load(endpoint, "fixture"));
    }
    @Test
    void topologyLocalAndSchemaBound() throws Exception {
        var c = config();
        assertThrows(ImportFailure.class, () -> ImportTopology.load(c, "different"));
        c.setTopologyFile("\\\\server\\share\\proof.json");
        assertThrows(ImportFailure.class, () -> ImportTopology.load(c, "fixture"));
    }
    @Test
    void urlCannotOverrideCredentialsOrDriverBounds() {
        for (String url : List.of("jdbc:postgresql://user:secret@localhost/db",
                "jdbc:postgresql://localhost/db?socketTimeout=0", "jdbc:postgresql://one,two/db",
                "jdbc:postgresql:db")) {
            assertThrows(ImportFailure.class, () -> ImportTopology.url(url));
        }
    }
    @Test
    void publicEndpointRequiresVerifiedTls() throws Exception {
        var c = config();
        c.setJdbcUrl("jdbc:postgresql://invalid.example/TEST_IMPORT");
        var proof = new ImportTopology(1L, "DIRECT", "TEST_CLUSTER", "TEST_IMPORT", "fixture",
                ImportPolicy.sha(c.getJdbcUrl()), ImportPolicy.sha(c.getUsername()), "2026-11-09T11:45:29Z",
                "TEST_OPERATOR", "TEST_NOT_APPROVAL", "TEST_LOCAL_ONLY", "loopback-fixture");
        Files.write(Path.of(c.getTopologyFile()), ImportJson.bytes(proof));
        c.setTopologySha256(ImportPolicy.sha(Files.readAllBytes(Path.of(c.getTopologyFile()))));
        assertThrows(ImportFailure.class, () -> ImportTopology.load(c, "fixture"));
    }
}
