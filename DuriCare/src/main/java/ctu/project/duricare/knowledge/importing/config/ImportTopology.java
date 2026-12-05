package ctu.project.duricare.knowledge.importing.config;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;

import ctu.project.duricare.knowledge.importing.exception.ImportFailure;
import ctu.project.duricare.knowledge.importing.service.ImportJson;
import ctu.project.duricare.knowledge.importing.service.ImportPolicy;

/** Hash-pinned operator evidence is distinct from a continuity probe. No URL heuristics. */
public record ImportTopology(Long version, String mode, String clusterRef, String database, String schema,
        String jdbcEndpointSha256, String databaseRoleSha256, String verifiedAt, String operatorReference,
        String approvalReference, String evidenceReference, String tlsMode) {
    public static ImportTopology load(ImportProperties.Admission config, String schema) {
        try {
            if (!"DIRECT".equals(config.getConnectionMode()) || config.getJdbcUrl() == null
                    || config.getUsername() == null || config.getUsername().isBlank() || config.getPassword() == null
                    || config.getPassword().isEmpty() || config.getTopologyFile() == null
                    || config.getTopologySha256() == null || !config.getTopologySha256().matches("[0-9a-f]{64}")) {
                fail();
            }
            if (!schema.matches("[a-z_][a-z0-9_]{0,62}")) {
                fail();
            }
            Path path = Path.of(config.getTopologyFile());
            if (!path.isAbsolute() || path.toString().startsWith("\\\\") || path.toString().startsWith("//")) {
                fail();
            }
            for (Path p = path; p != null; p = p.getParent()) {
                var attr = Files.readAttributes(p, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                if (attr.isSymbolicLink() || attr.isOther()) {
                    fail();
                }
            }
            if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                fail();
            }
            if (!Set.of("ntfs", "refs", "ext4", "xfs", "tmpfs", "overlay", "btrfs", "zfs")
                    .contains(Files.getFileStore(path).type().toLowerCase(Locale.ROOT))) {
                fail();
            }
            byte[] bytes;
            try (var in = Files.newInputStream(path)) {
                bytes = ImportPolicy.read(in, 16 * 1024, "request_too_large");
            }
            if (!ImportPolicy.sha(bytes).equals(config.getTopologySha256())) {
                fail();
            }
            ImportTopology proof = ImportJson.read(bytes, ImportTopology.class);
            if (!Long.valueOf(1).equals(proof.version) || !"DIRECT".equals(proof.mode) || !schema.equals(proof.schema)
                    || !ImportPolicy.sha(config.getJdbcUrl()).equals(proof.jdbcEndpointSha256)
                    || !ImportPolicy.sha(config.getUsername()).equals(proof.databaseRoleSha256)) {
                fail();
            }
            for (String s : List.of(proof.clusterRef, proof.database, proof.operatorReference, proof.approvalReference,
                    proof.evidenceReference)) {
                if (s.isBlank() || s.length() > 300) {
                    fail();
                }
            }
            if (proof.verifiedAt == null || !proof.verifiedAt.endsWith("Z")) {
                fail();
            }
            Instant.parse(proof.verifiedAt);
            URI uri = url(config.getJdbcUrl());
            if (!uri.getPath().equals("/" + proof.database)) {
                fail();
            }
            boolean loopback = Set.of("127.0.0.1", "localhost", "[::1]", "::1").contains(uri.getHost());
            if (!"verify-full".equals(proof.tlsMode) && !(loopback && "loopback-fixture".equals(proof.tlsMode))) {
                fail();
            }
            return proof;
        } catch (IOException | RuntimeException invalid) {
            throw new ImportFailure(503, "import_worker_unavailable");
        }
    }
    static URI url(String value) {
        if (!value.startsWith("jdbc:postgresql://")) {
            fail();
        }
        URI uri = URI.create(value.substring(5));
        if (!"postgresql".equals(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null
                || uri.getQuery() != null || uri.getFragment() != null || uri.getRawAuthority().contains(",")
                || uri.getPath() == null || uri.getPath().length() < 2) {
            fail();
        }
        return uri;
    }
    private static void fail() {
        throw new ImportFailure(503, "import_worker_unavailable");
    }
    public Properties driverProperties(ImportProperties.Admission config) {
        Properties p = new Properties();
        p.setProperty("user", config.getUsername());
        p.setProperty("password", config.getPassword());
        p.setProperty("loginTimeout", "3");
        p.setProperty("connectTimeout", "2");
        p.setProperty("socketTimeout", "2");
        p.setProperty("tcpKeepAlive", "true");
        p.setProperty("ApplicationName", "duricare-import-admission");
        p.setProperty("sslmode", "loopback-fixture".equals(tlsMode) ? "disable" : "verify-full");
        p.setProperty("options",
                "-c statement_timeout=2000 -c idle_session_timeout=5000 -c idle_in_transaction_session_timeout=3000");
        return p;
    }
}
