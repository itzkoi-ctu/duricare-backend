package duricare.acceptance.ki002;

import ctu.project.DuriCare.auth.*;
import ctu.project.DuriCare.expert.ExpertAuthorization;
import ctu.project.DuriCare.knowledge.governance.*;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** Previous pre-import JAR, same retained disposable DB, no import hook registered. */
@SpringBootConfiguration(proxyBeanMethods=false)
@EnableAutoConfiguration
@EntityScan("ctu.project.DuriCare")
@EnableJpaRepositories(basePackages={"ctu.project.DuriCare.auth","ctu.project.DuriCare.expert",
        "ctu.project.DuriCare.knowledge.governance","ctu.project.DuriCare.device.repository"})
@Import({SecurityConfig.class,JwtService.class,CurrentUserContext.class,AuthorizationExceptionHandler.class,
        ExpertAuthorization.class,GovernanceConfig.class,GovernanceSchemaCheck.class,WorkflowImport.class,
        KnowledgeDraftService.class,KnowledgeDraftController.class,GovernanceHttpAdvice.class,
        PublicationSchemaGenerationSafety.class,ctu.project.DuriCare.device.source.SourceSchemaGenerationSafety.class,
        ctu.project.DuriCare.device.source.SourceIdentityProperties.class})
public class LegacyAcceptanceApplication {
    public static void main(String[] args)throws Exception{
        FixtureSupport.guard();
        if(!"false".equals(System.getenv("KNOWLEDGE_IMPORT_ENABLED")))throw new IllegalStateException("Legacy must remain OFF");
        var app=new SpringApplication(LegacyAcceptanceApplication.class);
        app.setDefaultProperties(FixtureSupport.properties());app.run(args);
    }
}
