package ctu.project.DuriCare.knowledge.importing.ai;

import ctu.project.DuriCare.knowledge.governance.ImportGovernanceAccess;
import org.junit.jupiter.api.*;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AiConfigurationTest {
    @Test void offUnconfiguredStartupNeverConnectsQueriesOrInitializesProvider(){
        var data=mock(javax.sql.DataSource.class);var jdbc=new JdbcTemplate(data);
        new ApplicationContextRunner().withUserConfiguration(AiConfiguration.class)
                .withBean(JdbcTemplate.class,()->jdbc).withBean(ImportGovernanceAccess.class,()->mock(ImportGovernanceAccess.class))
                .withBean("transactionManager",PlatformTransactionManager.class,()->mock(PlatformTransactionManager.class))
                .withPropertyValues("knowledge.import.ai.enabled=false")
                .run(context->{assertNull(context.getStartupFailure());assertFalse(context.getBean(AiReadiness.class).healthy());verifyNoInteractions(data);});
    }
    @Test void offWorkerCreatesNoSdkClientAndOnUnverifiedFailsWithoutRepair(){
        var p=new AiProperties();var store=mock(AiStore.class);var readiness=new AiReadiness(p,store);readiness.initialize();verifyNoInteractions(store);
        p.setEnabled(true);assertThrows(AiFailure.class,readiness::initialize);verifyNoInteractions(store);
    }
    @Test void runtimeYamlAndExampleKeepLaneOffAndDdlExplicit()throws Exception{
        String yaml=java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/application.yml"));
        assertTrue(yaml.contains("${KNOWLEDGE_IMPORT_AI_ENABLED:false}"));assertTrue(yaml.contains("${KNOWLEDGE_IMPORT_AI_DATABASE_ROLE_PROFILE:UNVERIFIED}"));
        assertFalse(yaml.contains("knowledge-import-ai-expand.sql"));assertTrue(AiCatalog.resource("knowledge-import-ai-expand.sql").contains("KIA_PRECHECK_IDENTITY_OR_BASELINE_NOT_VERIFIED"));
    }
}
