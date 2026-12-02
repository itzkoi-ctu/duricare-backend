package ctu.project.DuriCare.knowledge.governance;

import ctu.project.DuriCare.testing.IsolatedDatabaseTest;
import ctu.project.DuriCare.testing.TestDatabaseGuard;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import java.nio.file.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

@IsolatedDatabaseTest
@EnabledIfSystemProperty(named="pgcat.roundtrip",matches="seed|verify")
class PostgresCatalogDumpRestoreTest {
    @Test void realDumpRestoreAcrossTwoDisposableServers(TestInfo info) throws Exception {
        var f=new GovernanceMigrationTest();
        boolean seed="seed".equals(System.getProperty("pgcat.roundtrip"));
        Path marker=Path.of("target/pgcat-roundtrip-schema.txt");
        if(seed) {
            f.fixture(info); f.migrate();
            for(String file:List.of("knowledge-gov002.sql","knowledge-publication-foundation.sql","knowledge-publication-worker.sql","knowledge-origin-expand.sql","knowledge-origin-verifiers.sql")) f.run(file);
            f.seed();
            Files.writeString(marker,f.schema);
        } else {
            f.schema=Files.readString(marker).trim();
            assertThat(f.schema).matches("test_gov001_[a-f0-9]{32}");
            f.db=TestDatabaseGuard.connection();
        }
        var jdbc=new JdbcTemplate(new SingleConnectionDataSource(f.db,true));
        Runnable ready=()->{
            new GovernanceSchemaCheck(jdbc,f.schema).requireReady();
            new GovernanceWorkflowSchema(jdbc,f.schema).requireReady();
            new PublicationSchema(jdbc,f.schema,false).requireWorkerReady();
        };
        try {
            if(seed) {ready.run();return;}
            String records=f.records();
            assertThatThrownBy(ready::run).isInstanceOf(GovernanceException.class);
            f.run("postgres-catalog-compat-expand.sql"); ready.run();
            assertThat(f.records()).isEqualTo(records);
            f.run("postgres-catalog-compat-rollback.sql");
            assertThatThrownBy(ready::run).isInstanceOf(GovernanceException.class);
            f.run("postgres-catalog-compat-expand.sql"); ready.run();
            assertThat(f.records()).isEqualTo(records);
        } finally { f.db.close(); } // Synthetic schemas retained for independent dump/hash evidence.
    }
}
