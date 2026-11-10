package ctu.project.DuriCare.knowledge.governance;

import ctu.project.DuriCare.knowledge.importing.*;
import ctu.project.DuriCare.testing.*;
import org.junit.jupiter.api.*;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.*;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@IsolatedDatabaseTest
class ImportStartupIntegrationTest {
    static String schema="test_gov002_c_"+UUID.randomUUID().toString().replace("-","");
    @org.springframework.boot.test.context.TestConfiguration(proxyBeanMethods=false)
    @EntityScan("ctu.project.DuriCare")
    @Import({ImportConfiguration.class,ImportController.class,PublicationSchemaGenerationSafety.class,ctu.project.DuriCare.device.source.SourceSchemaGenerationSafety.class,ctu.project.DuriCare.device.source.SourceIdentityProperties.class})
    static class Model { }
    @BeforeAll static void model()throws Exception{GovernanceHttpFixture.createModel(schema);}
    ApplicationContextRunner startup(String... extra){return new ApplicationContextRunner().withInitializer(new ConfigDataApplicationContextInitializer())
        .withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class,JdbcTemplateAutoConfiguration.class,DataSourceTransactionManagerAutoConfiguration.class,HibernateJpaAutoConfiguration.class))
        .withUserConfiguration(Model.class).withBean(ImportGovernanceAccess.class,()->mock(ImportGovernanceAccess.class)).withBean(IKnowledgeDraftService.class,()->mock(IKnowledgeDraftService.class))
        .withBean("knowledgeGovernanceClock",Clock.class,Clock::systemUTC)
        .withPropertyValues("spring.datasource.url="+System.getenv("IOTLAB_TEST_DB_URL"),"spring.datasource.username="+System.getenv("IOTLAB_TEST_DB_USERNAME"),"spring.datasource.password="+System.getenv("IOTLAB_TEST_DB_PASSWORD"),"spring.jpa.properties.hibernate.default_schema="+schema,"spring.main.web-application-type=none").withPropertyValues(extra);}
    String inventory()throws Exception{try(var c=TestDatabaseGuard.connection();var s=c.createStatement();var r=s.executeQuery("SELECT md5(string_agg(c.relname||':'||a.attname||':'||a.atttypid||':'||a.attnotnull,',' ORDER BY c.relname,a.attnum)) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace JOIN pg_attribute a ON a.attrelid=c.oid WHERE n.nspname='"+schema+"' AND a.attnum>0 AND NOT a.attisdropped")){r.next();return r.getString(1);}}
    @Test void offBeforeAndAfterExpansionHasNoImportRuntimeOrDdl()throws Exception{
        var before=inventory();
        java.util.function.Consumer<org.springframework.boot.test.context.assertj.AssertableApplicationContext> check=c->{assertThat(c).hasNotFailed();assertThat(c.getBean(ImportProperties.class).isEnabled()).isFalse();
            assertThat(c.getBeansOfType(ImportStore.class)).isEmpty();assertThat(c.getBeansOfType(ImportPrivateRoot.class)).isEmpty();assertThat(c.getBeansOfType(ImportAdmission.class)).isEmpty();assertThat(c.getBeansOfType(ImportChildProcess.class)).isEmpty();assertThat(c.getBeansOfType(ImportJanitor.class)).isEmpty();assertThat(c.getBeansOfType(ImportDraftHook.class)).isEmpty();
            assertThat(c.getBean(ImportController.class).capabilities().enabled()).isFalse();assertThat(c.getEnvironment().getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");assertThat(c.getEnvironment().getProperty("spring.sql.init.mode")).isEqualTo("never");};
        startup().run(c->check.accept(c));assertThat(inventory()).isEqualTo(before);
        try(var c=TestDatabaseGuard.connection();var s=c.createStatement()){s.execute(ImportCatalog.resource("knowledge-import-expand.sql").replace("__SCHEMA__",schema));}
        var expanded=inventory();startup().run(c->check.accept(c));assertThat(inventory()).isEqualTo(expanded);
    }
    @Test void unsafeAutomaticDdlStillFailsWithoutChangingCatalog()throws Exception{var before=inventory();for(String override:List.of("spring.jpa.hibernate.ddl-auto=update","spring.sql.init.mode=always","spring.jpa.properties.jakarta.persistence.schema-generation.database.action=create")){startup(override).run(c->assertThat(c).hasFailed());assertThat(inventory()).isEqualTo(before);}}
    @Test void onMissingRootOrTopologyFailsClosedWithoutDdl()throws Exception{var before=inventory();startup("knowledge.import.enabled=true").run(c->assertThat(c).hasFailed());assertThat(inventory()).isEqualTo(before);}
    @Test void onBeforeExpansionWithValidDirectProofFailsCatalogWithoutCreatingTables()throws Exception{
        String target="test_gov002_c_"+UUID.randomUUID().toString().replace("-","");GovernanceHttpFixture.createModel(target);
        var parent=Files.createTempDirectory("test-import-startup-");var proof=new ImportTopology(1L,"DIRECT","TEST-cluster","knowledge_import_test",target,ImportPolicy.sha(System.getenv("IOTLAB_TEST_DB_URL")),ImportPolicy.sha(System.getenv("IOTLAB_TEST_DB_USERNAME")),Instant.now().toString(),"TEST-operator","HUMAN-C0-v2-disposable","TEST-proof","loopback-fixture");
        var file=parent.resolve("topology.json");Files.write(file,ImportJson.bytes(proof));
        startup("knowledge.import.enabled=true","spring.jpa.properties.hibernate.default_schema="+target,"knowledge.import.private-root="+parent.resolve("root"),"knowledge.import.admission.connection-mode=DIRECT","knowledge.import.admission.jdbc-url="+System.getenv("IOTLAB_TEST_DB_URL"),"knowledge.import.admission.username="+System.getenv("IOTLAB_TEST_DB_USERNAME"),"knowledge.import.admission.password="+System.getenv("IOTLAB_TEST_DB_PASSWORD"),"knowledge.import.admission.topology-file="+file,"knowledge.import.admission.topology-sha256="+ImportPolicy.sha(Files.readAllBytes(file))).run(c->{assertThat(c).hasFailed();assertThat(c.getStartupFailure()).hasStackTraceContaining("import_schema_not_ready");});
        try(var c=TestDatabaseGuard.connection();var s=c.createStatement();var r=s.executeQuery("SELECT count(*) FROM pg_tables WHERE schemaname='"+target+"' AND tablename LIKE 'knowledge_import_%'")){r.next();assertThat(r.getInt(1)).isZero();}
    }
}
