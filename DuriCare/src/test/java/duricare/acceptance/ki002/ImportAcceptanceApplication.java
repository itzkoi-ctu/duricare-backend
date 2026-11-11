package duricare.acceptance.ki002;

import ctu.project.DuriCare.auth.*;
import ctu.project.DuriCare.expert.ExpertAuthorization;
import ctu.project.DuriCare.knowledge.governance.*;
import ctu.project.DuriCare.knowledge.importing.*;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** Test-classpath module launcher. Deliberately not the full DuriCareApplication. */
@SpringBootConfiguration(proxyBeanMethods=false)
@EnableAutoConfiguration
@EntityScan("ctu.project.DuriCare")
@EnableJpaRepositories(basePackages={"ctu.project.DuriCare.auth","ctu.project.DuriCare.expert",
        "ctu.project.DuriCare.knowledge.governance","ctu.project.DuriCare.device.repository"})
@Import({SecurityConfig.class,JwtService.class,CurrentUserContext.class,AuthorizationExceptionHandler.class,
        ExpertAuthorization.class,GovernanceConfig.class,GovernanceSchemaCheck.class,WorkflowImport.class,
        KnowledgeDraftService.class,KnowledgeDraftController.class,GovernanceHttpAdvice.class,
        ImportGovernanceAccess.class,ImportConfiguration.class,ImportController.class,ImportAdvice.class,
        PublicationSchemaGenerationSafety.class,ctu.project.DuriCare.device.source.SourceSchemaGenerationSafety.class,
        ctu.project.DuriCare.device.source.SourceIdentityProperties.class})
public class ImportAcceptanceApplication {
    public static void main(String[] args)throws Exception{
        FixtureSupport.guard();
        var app=new SpringApplication(ImportAcceptanceApplication.class);
        app.setDefaultProperties(FixtureSupport.properties());
        app.run(args);
    }
}
