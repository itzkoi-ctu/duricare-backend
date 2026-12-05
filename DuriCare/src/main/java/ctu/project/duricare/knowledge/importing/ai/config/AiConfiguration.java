package ctu.project.duricare.knowledge.importing.ai.config;

import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import ctu.project.duricare.knowledge.governance.service.ImportGovernanceAccess;
import ctu.project.duricare.knowledge.importing.ai.client.AiProvider;
import ctu.project.duricare.knowledge.importing.ai.exception.AiFailure;
import ctu.project.duricare.knowledge.importing.ai.repository.AiStore;
import ctu.project.duricare.knowledge.importing.ai.service.AiPolicy;
import ctu.project.duricare.knowledge.importing.ai.service.AiSuggestionService;
import ctu.project.duricare.knowledge.importing.ai.worker.AiWorker;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AiProperties.class)
public class AiConfiguration {
    @Bean
    AiStore aiStore(JdbcTemplate jdbc,
            @Value("${spring.jpa.properties.hibernate.default_schema:public}") String schema) {
        return new AiStore(jdbc, "duricare_import_ai", schema);
    }
    @Bean
    AiReadiness aiReadiness(AiProperties p, AiStore store) {
        return new AiReadiness(p, store);
    }
    @Bean
    AiSuggestionService aiSuggestionService(ImportGovernanceAccess access, AiStore store, AiReadiness readiness,
            @Qualifier("transactionManager") PlatformTransactionManager manager) {
        return new AiSuggestionService(access, store, readiness, new TransactionTemplate(manager));
    }
    @Bean(destroyMethod = "close")
    AiWorker aiWorker(AiSuggestionService service, Environment environment) {
        return new AiWorker(service, () -> new AiProvider(environment.getProperty("spring.ai.deepseek.api-key")));
    }
    @Bean
    SmartInitializingSingleton aiInitialize(AiProperties p, AiReadiness readiness, AiWorker worker,
            Environment environment) {
        return () -> {
            if (p.isEnabled()) {
                if (!"validate".equals(environment.getProperty("spring.jpa.hibernate.ddl-auto"))
                        || !"never".equals(environment.getProperty("spring.sql.init.mode"))
                        || !environment.getProperty("knowledge.import.enabled", Boolean.class, false)) {
                    throw new AiFailure(503, "ai_schema_not_ready");
                }
                if (environment.getProperty("spring.ai.deepseek.api-key", "").isBlank()
                        || !AiPolicy.MODEL.equals(environment.getProperty("spring.ai.deepseek.chat.options.model"))) {
                    throw new AiFailure(503, "ai_provider_unavailable");
                }
            }
            readiness.initialize();
        };
    }
    @Bean
    ApplicationListener<ApplicationReadyEvent> aiStartAfterApplicationReady(AiWorker worker) {
        return event -> worker.start();
    }
}
