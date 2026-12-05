package ctu.project.duricare.knowledge.importing.ai.service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import ctu.project.duricare.knowledge.governance.service.ImportGovernanceAccess;
import ctu.project.duricare.knowledge.importing.ai.config.AiConfiguration;
import ctu.project.duricare.knowledge.importing.ai.config.AiProperties;
import ctu.project.duricare.knowledge.importing.ai.config.AiReadiness;
import ctu.project.duricare.knowledge.importing.ai.exception.AiFailure;
import ctu.project.duricare.knowledge.importing.ai.repository.AiCatalog;
import ctu.project.duricare.knowledge.importing.ai.repository.AiStore;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class AiConfigurationTest {
    @Test
    void offUnconfiguredStartupNeverConnectsQueriesOrInitializesProvider() {
        var data = mock(DataSource.class);
        var jdbc = new JdbcTemplate(data);
        new ApplicationContextRunner().withUserConfiguration(AiConfiguration.class)
                .withBean(JdbcTemplate.class, () -> jdbc)
                .withBean(ImportGovernanceAccess.class, () -> mock(ImportGovernanceAccess.class))
                .withBean("transactionManager", PlatformTransactionManager.class,
                        () -> mock(PlatformTransactionManager.class))
                .withPropertyValues("knowledge.import.ai.enabled=false").run(context -> {
                    assertNull(context.getStartupFailure());
                    assertFalse(context.getBean(AiReadiness.class).healthy());
                    verifyNoInteractions(data);
                });
    }
    @Test
    void offWorkerCreatesNoSdkClientAndOnUnverifiedFailsWithoutRepair() {
        var p = new AiProperties();
        var store = mock(AiStore.class);
        var readiness = new AiReadiness(p, store);
        readiness.initialize();
        verifyNoInteractions(store);
        p.setEnabled(true);
        assertThrows(AiFailure.class, readiness::initialize);
        verifyNoInteractions(store);
    }
    @Test
    void runtimeYamlAndExampleKeepLaneOffAndDdlExplicit() throws Exception {
        String yaml = Files.readString(Path.of("src/main/resources/application.yml"));
        assertTrue(yaml.contains("${KNOWLEDGE_IMPORT_AI_ENABLED:false}"));
        assertTrue(yaml.contains("${KNOWLEDGE_IMPORT_AI_DATABASE_ROLE_PROFILE:UNVERIFIED}"));
        assertFalse(yaml.contains("knowledge-import-ai-expand.sql"));
        assertTrue(AiCatalog.resource("knowledge-import-ai-expand.sql")
                .contains("KIA_PRECHECK_IDENTITY_OR_BASELINE_NOT_VERIFIED"));
    }
}
