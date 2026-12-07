package ctu.project.duricare.care.planning.config;

import java.time.Clock;
import java.util.Set;

import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import ctu.project.duricare.care.planning.exception.CarePlanFailure;
import ctu.project.duricare.care.planning.repository.CarePlanRepository;
import ctu.project.duricare.care.planning.repository.CareReminderRepository;
import ctu.project.duricare.care.planning.service.CareDraftService;
import ctu.project.duricare.care.planning.service.CareEligibilityService;
import ctu.project.duricare.care.planning.service.CareExecutionService;
import ctu.project.duricare.care.planning.service.CarePlanAcceptanceService;
import ctu.project.duricare.care.planning.service.CarePlanAccess;
import ctu.project.duricare.care.planning.service.CarePlanService;
import ctu.project.duricare.care.planning.service.CareProfileService;
import ctu.project.duricare.care.planning.service.CareReminderTransport;
import ctu.project.duricare.care.planning.service.CareRuleEvidence;
import ctu.project.duricare.care.planning.service.CareRuleService;
import ctu.project.duricare.care.planning.service.CareWorkerStatus;
import ctu.project.duricare.care.planning.service.FertilizerDoseCalculator;
import ctu.project.duricare.care.planning.service.NutritionLedgerService;
import ctu.project.duricare.care.planning.worker.CareReminderWorker;
import ctu.project.duricare.identity.security.CurrentUserContext;

@Configuration(proxyBeanMethods = false)
public class CarePlanConfiguration {
    @Bean
    static BeanFactoryPostProcessor carePlanDdlSafety(Environment environment) {
        return beanFactory -> {
            boolean enabled = environment.getProperty("care.plan.enabled", Boolean.class,
                    environment.getProperty("CROP_CARE_PLAN_ENABLED", Boolean.class, false));
            if (enabled && (!Set.of("validate", "none")
                    .contains(environment.getProperty("spring.jpa.hibernate.ddl-auto", "update"))
                    || !"never".equals(environment.getProperty("spring.sql.init.mode", "never")))) {
                throw new CarePlanFailure(503, "CCP_EXPLICIT_SCHEMA_REQUIRED");
            }
        };
    }

    @Bean
    CarePlanRepository carePlanRepository(JdbcTemplate jdbc, Environment environment) {
        return new CarePlanRepository(jdbc,
                environment.getProperty("spring.jpa.properties.hibernate.default_schema", "public"));
    }

    @Bean
    CarePlanService carePlanService(CarePlanRepository repository, CurrentUserContext users, CarePlanSettings settings,
            PlatformTransactionManager transactionManager, CareRuleEvidence evidence, CareWorkerStatus status) {
        var transaction = new TransactionTemplate(transactionManager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        transaction.setTimeout(10);
        var calculator = new FertilizerDoseCalculator();
        Clock clock = Clock.systemUTC();
        var rules = new CareRuleService(repository, evidence, clock);
        var ledger = new NutritionLedgerService(repository);
        var drafts = new CareDraftService(repository, rules, calculator, clock);
        var profiles = new CareProfileService(repository, calculator, clock);
        var acceptance = new CarePlanAcceptanceService(repository, drafts, rules, ledger, calculator);
        var executions = new CareExecutionService(repository, ledger, calculator, rules, clock);
        var eligibility = new CareEligibilityService(repository, rules, clock);
        var service = new CarePlanService(repository, new CarePlanAccess(users, repository), settings, transaction,
                profiles, drafts, acceptance, executions, eligibility, clock, rules);
        service.workerStatus(status);
        return service;
    }

    @Bean
    SmartInitializingSingleton carePlanStartup(CarePlanRepository repository, CarePlanSettings settings) {
        return () -> {
            if (settings.enabled()) {
                repository.requireSchema();
            }
        };
    }

    @Bean
    CareReminderWorker careReminderWorker(CarePlanRepository repository, CarePlanSettings settings,
            PlatformTransactionManager manager, CareReminderTransport transport, CareRuleEvidence evidence,
            CareWorkerStatus status) {
        var transactions = new TransactionTemplate(manager);
        transactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        transactions.setTimeout(10);
        Clock clock = Clock.systemUTC();
        var eligibility = new CareEligibilityService(repository, new CareRuleService(repository, evidence, clock),
                clock);
        var worker = new CareReminderWorker(settings, repository, new CareReminderRepository(repository), transport,
                eligibility, transactions, clock);
        worker.status(status);
        return worker;
    }

    @Bean
    CareWorkerStatus careWorkerStatus() {
        return new CareWorkerStatus();
    }

}
