package ctu.project.duricare.care.planning.ai.config;

import java.time.Clock;
import java.util.Set;

import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.transaction.PlatformTransactionManager;

import ctu.project.duricare.care.planning.ai.client.CareAiDeepSeekClient;
import ctu.project.duricare.care.planning.ai.repository.CareAiCatalog;
import ctu.project.duricare.care.planning.ai.service.CareAiAdoptionService;
import ctu.project.duricare.care.planning.ai.service.CareAiContextCollector;
import ctu.project.duricare.care.planning.ai.service.CareAiFailure;
import ctu.project.duricare.care.planning.ai.service.CareAiKnowledgePort;
import ctu.project.duricare.care.planning.ai.service.CareAiProposalService;
import ctu.project.duricare.care.planning.ai.service.CareAiWeatherPort;
import ctu.project.duricare.care.planning.ai.worker.CareAiWorker;
import ctu.project.duricare.care.planning.config.CarePlanSettings;
import ctu.project.duricare.care.planning.repository.CarePlanRepository;
import ctu.project.duricare.care.planning.service.CareDraftService;
import ctu.project.duricare.care.planning.service.CarePlanService;
import ctu.project.duricare.care.planning.service.CareRuleEvidence;
import ctu.project.duricare.care.planning.service.CareRuleService;
import ctu.project.duricare.care.planning.service.FertilizerDoseCalculator;
import ctu.project.duricare.identity.security.CurrentUserContext;

@Configuration(proxyBeanMethods = false)
public class CareAiConfiguration {
    @Bean
    static BeanFactoryPostProcessor careAiDdlSafety(Environment environment) {
        return beanFactory -> {
            boolean enabled = environment.getProperty("care.ai.enabled", Boolean.class,
                    environment.getProperty("CROP_CARE_AI_ENABLED", Boolean.class, false));
            if (enabled && (!Set.of("validate", "none")
                    .contains(environment.getProperty("spring.jpa.hibernate.ddl-auto", "update"))
                    || !"never".equals(environment.getProperty("spring.sql.init.mode", "never")))) {
                throw new CareAiFailure(503, "CCPA_SCHEMA_NOT_READY");
            }
        };
    }

    @Bean
    CareAiContextCollector careAiContextCollector(CarePlanRepository store, CareRuleEvidence evidence) {
        Clock clock = Clock.systemUTC();
        return new CareAiContextCollector(store, new CareRuleService(store, evidence, clock), clock);
    }

    @Bean(destroyMethod = "close")
    CareAiProposalService careAiProposalService(CarePlanRepository store, CurrentUserContext users,
            CareAiSettings settings, CarePlanSettings main, PlatformTransactionManager manager,
            CareAiContextCollector collector, CareAiKnowledgePort knowledge, CareAiWeatherPort weather,
            Environment environment) {
        return new CareAiProposalService(store, users, settings, main, manager, collector, knowledge, weather,
                new CareAiDeepSeekClient(environment.getProperty("spring.ai.deepseek.api-key", ""),
                        environment.getProperty("spring.ai.deepseek.chat.options.model", "")),
                Clock.systemUTC());
    }

    @Bean
    CareAiAdoptionService careAiAdoptionService(CarePlanRepository store, CareAiContextCollector collector,
            CareAiKnowledgePort knowledge, CareAiSettings settings, CareRuleEvidence evidence, CarePlanService manual,
            CareAiWeatherPort weather) {
        Clock clock = Clock.systemUTC();
        var drafts = new CareDraftService(store, new CareRuleService(store, evidence, clock),
                new FertilizerDoseCalculator(), clock);
        var support = new CareAiAdoptionService(store, collector, knowledge, settings, drafts, clock, weather);
        manual.aiSupport(support);
        return support;
    }

    @Bean
    SmartInitializingSingleton careAiStartup(CarePlanRepository store, CareAiSettings settings, CarePlanSettings main,
            CareAiAdoptionService support, Environment environment) {
        return () -> {
            if (settings.enabled()) {
                if (!main.enabled() || environment.getProperty("spring.ai.deepseek.api-key", "").isBlank()
                        || environment.getProperty("spring.ai.deepseek.chat.options.model", "").isBlank()) {
                    throw new CareAiFailure(503, "CCPA_SCHEMA_NOT_READY");
                }
                CareAiCatalog.verify(store);
            }
        };
    }

    @Bean(initMethod = "start", destroyMethod = "close")
    CareAiWorker careAiWorker(CareAiProposalService service, CareAiAdoptionService support) {
        var worker = new CareAiWorker(service);
        support.workerState(worker::state);
        return worker;
    }
}
