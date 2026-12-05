package duricare.acceptance.ki002;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

import ctu.project.duricare.identity.exception.AuthorizationExceptionHandler;
import ctu.project.duricare.identity.expert.service.ExpertAuthorization;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.identity.security.JwtService;
import ctu.project.duricare.identity.security.SecurityConfig;
import ctu.project.duricare.knowledge.governance.config.GovernanceConfig;
import ctu.project.duricare.knowledge.governance.controller.GovernanceHttpAdvice;
import ctu.project.duricare.knowledge.governance.controller.KnowledgeDraftController;
import ctu.project.duricare.knowledge.governance.repository.GovernanceSchemaCheck;
import ctu.project.duricare.knowledge.governance.service.ImportGovernanceAccess;
import ctu.project.duricare.knowledge.governance.service.KnowledgeDraftService;
import ctu.project.duricare.knowledge.importing.config.ImportConfiguration;
import ctu.project.duricare.knowledge.importing.controller.ImportAdvice;
import ctu.project.duricare.knowledge.importing.controller.ImportController;
import ctu.project.duricare.knowledge.publication.config.PublicationSchemaGenerationSafety;
import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.config.SourceSchemaGenerationSafety;

/** Test-classpath module launcher. Deliberately not the full DuriCareApplication. */
@SpringBootConfiguration(proxyBeanMethods = false)
@EnableAutoConfiguration
@EntityScan("ctu.project.duricare")
@EnableJpaRepositories(basePackages = {"ctu.project.duricare.alerting.repository",
        "ctu.project.duricare.farm.repository", "ctu.project.duricare.identity.controller",
        "ctu.project.duricare.identity.dto", "ctu.project.duricare.identity.entity",
        "ctu.project.duricare.identity.exception", "ctu.project.duricare.identity.expert.controller",
        "ctu.project.duricare.identity.expert.dto", "ctu.project.duricare.identity.expert.entity",
        "ctu.project.duricare.identity.expert.exception", "ctu.project.duricare.identity.expert.repository",
        "ctu.project.duricare.identity.expert.service", "ctu.project.duricare.identity.repository",
        "ctu.project.duricare.identity.security", "ctu.project.duricare.identity.service",
        "ctu.project.duricare.knowledge.governance", "ctu.project.duricare.knowledge.publication.client",
        "ctu.project.duricare.knowledge.publication.config", "ctu.project.duricare.knowledge.publication.controller",
        "ctu.project.duricare.knowledge.publication.dto", "ctu.project.duricare.knowledge.publication.entity",
        "ctu.project.duricare.knowledge.publication.exception", "ctu.project.duricare.knowledge.publication.port",
        "ctu.project.duricare.knowledge.publication.repository", "ctu.project.duricare.knowledge.publication.service",
        "ctu.project.duricare.knowledge.publication.worker", "ctu.project.duricare.knowledge.retrieval.config",
        "ctu.project.duricare.knowledge.retrieval.repository", "ctu.project.duricare.knowledge.retrieval.service",
        "ctu.project.duricare.telemetry.repository"})
@Import({SecurityConfig.class, JwtService.class, CurrentUserContext.class, AuthorizationExceptionHandler.class,
        ExpertAuthorization.class, GovernanceConfig.class, GovernanceSchemaCheck.class, WorkflowImport.class,
        KnowledgeDraftService.class, KnowledgeDraftController.class, GovernanceHttpAdvice.class,
        ImportGovernanceAccess.class, ImportConfiguration.class, ImportController.class, ImportAdvice.class,
        PublicationSchemaGenerationSafety.class, SourceSchemaGenerationSafety.class, SourceIdentityProperties.class})
public class ImportAcceptanceApplication {
    public static void main(String[] args) throws Exception {
        FixtureSupport.guard();
        var app = new SpringApplication(ImportAcceptanceApplication.class);
        app.setDefaultProperties(FixtureSupport.properties());
        app.run(args);
    }
}
