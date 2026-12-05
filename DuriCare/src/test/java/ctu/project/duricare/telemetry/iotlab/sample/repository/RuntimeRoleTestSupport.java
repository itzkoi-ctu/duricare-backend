package ctu.project.duricare.telemetry.iotlab.sample.repository;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import jakarta.persistence.EntityManagerFactory;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import ctu.project.duricare.telemetry.iotlab.sample.service.SampleCodec;
import ctu.project.duricare.telemetry.iotlab.sample.service.SampleCodecTestAccess;
import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.repository.SourceSchemaCheck;
import ctu.project.duricare.telemetry.source.service.IdempotentReadingWriter;

public final class RuntimeRoleTestSupport {
    public static SampleResources resources(HikariDataSource pool, String schema, String database, String role,
            String receipts, EntityManagerFactory emf) {
        var jdbc = new JdbcTemplate(pool);
        var tx = new TransactionTemplate(new JdbcTransactionManager(pool));
        var captured = tx.execute(s -> SampleLegacyProof.capture(jdbc, schema, receipts));
        var proof = SampleLegacyProof.fixture(SampleCodecTestAccess.JSON.readTree(captured), receipts);
        return new SampleResources(pool, schema, database, role, proof, new IdempotentReadingWriter(jdbc,
                new SourceSchemaCheck(jdbc, emf), new SourceIdentityProperties(true, false)),
                new SourceSchemaCheck(jdbc, emf));
    }
    public static void ready(SampleResources resources) {
        new TransactionTemplate(resources.manager).executeWithoutResult(s -> resources.requireReady());
    }
    public static boolean closed(SampleResources resources) {
        return ((HikariDataSource) resources.dataSource()).isClosed();
    }
    public static Map<String, Object> identity(SampleResources resources) {
        return new TransactionTemplate(resources.manager).execute(s -> resources.jdbc
                .queryForMap("SELECT current_user AS role,current_database() AS database,pg_backend_pid() AS pid"));
    }

    public static void forged(SampleStore s, SampleResources resources, Object a, Object permit, String kind) {
        SampleTestSupport.writeWithPermit(s, resources.writer(), a, permit, kind, !kind.equals("transaction"));
    }

    public static void exportAndVerify(SampleResources resources, String legacy, String receipts, Path output)
            throws Exception {
        var captured = new TransactionTemplate(resources.manager)
                .execute(s -> SampleLegacyProof.capture(resources.jdbc, resources.schema, receipts));
        Files.createDirectories(output);
        Files.writeString(output.resolve("catalog.json"), captured);
        var wrapped = SampleCodecTestAccess.JSON
                .writeValueAsString(Map.of("format", "RR-1", "schema", resources.schema, "database", resources.database,
                        "legacyRole", legacy, "catalog", SampleCodecTestAccess.JSON.readTree(captured)));
        var file = output.resolve("proof-java.json").toAbsolutePath();
        Files.writeString(file, wrapped);
        if (SampleLegacyProof.load(file, SampleCodec.sha(wrapped), resources.schema, resources.database) == null) {
            throw new AssertionError();
        }
        Files.writeString(output.resolve("scope.json"), SampleCodecTestAccess.JSON.writeValueAsString(
                Map.of("schema", resources.schema, "database", resources.database, "legacyRole", legacy)));

    }
}
