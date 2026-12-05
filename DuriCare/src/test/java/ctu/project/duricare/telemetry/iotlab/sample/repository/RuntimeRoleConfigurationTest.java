package ctu.project.duricare.telemetry.iotlab.sample.repository;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import javax.sql.DataSource;

import jakarta.persistence.EntityManagerFactory;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.transaction.PlatformTransactionManager;

import ctu.project.duricare.telemetry.iotlab.sample.config.SampleSettings;
import ctu.project.duricare.telemetry.iotlab.sample.exception.SampleFailure;
import ctu.project.duricare.telemetry.iotlab.sample.service.SampleCodec;
import ctu.project.duricare.telemetry.source.repository.SourceSchemaCheck;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.isNotNull;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class RuntimeRoleConfigurationTest {
    @TempDir
    Path temp;
    SourceSchemaCheck source() {
        var s = mock(SourceSchemaCheck.class);
        when(s.schema()).thenReturn("public");
        return s;
    }
    EntityManagerFactory emf() {
        return mock(EntityManagerFactory.class);
    }
    MockEnvironment config() throws Exception {
        var proof = temp.resolve("source-proof.json");
        Files.writeString(proof,
                "{\"format\":\"RR-1\",\"schema\":\"public\",\"database\":\"test_rr\",\"legacyRole\":\"postgres\",\"catalog\":{\"policyRoles\":[[\"zs_runtime_insert\",[\"postgres\"]],[\"zs_runtime_select\",[\"postgres\"]]]}}");
        var ca = temp.resolve("ca.crt");
        Files.writeString(ca, "TEST-no-connection\n");
        return new MockEnvironment()
                .withProperty("IOTLAB_SAMPLE_JDBC_URL", "jdbc:postgresql://127.0.0.1:1/test_rr?prepareThreshold=0")
                .withProperty("IOTLAB_SAMPLE_USERNAME", "duricare_sample_runtime.testref")
                .withProperty("IOTLAB_SAMPLE_PASSWORD", "TEST-sample-password")
                .withProperty("IOTLAB_SAMPLE_SSLROOTCERT", ca.toString())
                .withProperty("IOTLAB_SAMPLE_SOURCE_PROOF", proof.toString())
                .withProperty("IOTLAB_SAMPLE_SOURCE_PROOF_SHA256", SampleCodec.sha(Files.readString(proof)));
    }
    @Test
    void disabledResourcesRequireNoCredentialsAndCreateNoPool() {
        var e = new MockEnvironment();
        var schema = source();
        var resources = new SampleResources(new SampleSettings(false, true), e, schema, emf());
        assertThat(resources.allocated()).isFalse();
        assertThat(resources.jdbc).isNull();
        assertThat(resources.manager).isNull();
        assertThatThrownBy(resources::dataSource).isInstanceOf(SampleFailure.class).extracting("code")
                .isEqualTo("ITS_DISABLED");
        resources.destroy();
        verify(schema).schema();
        verifyNoMoreInteractions(schema);
    }
    @Test
    void missingConfigurationFailsWithoutPrintingSecret() {
        assertThatThrownBy(
                () -> new SampleResources(new SampleSettings(true, true), new MockEnvironment(), source(), emf()))
                .hasMessage("ITS_SAMPLE_CONFIGURATION_INVALID").hasNoCause();
    }
    @ParameterizedTest
    @ValueSource(strings = {"postgres", "postgres.testref", "duricare_runtime", "duricare_sample_runtime/other",
            "duricare_sample_runtime x"})
    void elevatedOrUnrelatedUserRejected(String username) throws Exception {
        var e = config().withProperty("IOTLAB_SAMPLE_USERNAME", username);
        assertThatThrownBy(() -> new SampleResources(new SampleSettings(true, true), e, source(), emf()))
                .hasMessage("ITS_SAMPLE_CONFIGURATION_INVALID");
    }
    @ParameterizedTest
    @ValueSource(strings = {"sslmode=disable", "options=-crole=postgres", "currentSchema=other",
            "prepareThreshold=0&sslmode=require"})
    void urlCannotOverrideTlsRoleOrSchema(String query) throws Exception {
        var e = config().withProperty("IOTLAB_SAMPLE_JDBC_URL", "jdbc:postgresql://127.0.0.1:1/test_rr?" + query);
        assertThatThrownBy(() -> new SampleResources(new SampleSettings(true, true), e, source(), emf()))
                .hasMessage("ITS_SAMPLE_CONFIGURATION_INVALID");
    }
    @Test
    void proofHashAndScopeAreExact() throws Exception {
        var e = config();
        var path = Path.of(e.getProperty("IOTLAB_SAMPLE_SOURCE_PROOF"));
        assertThatThrownBy(() -> SampleLegacyProof.load(path, "0".repeat(64), "public", "test_rr"))
                .hasMessage("ITS_SOURCE_PROOF_INVALID");
        assertThatThrownBy(() -> SampleLegacyProof.load(path, e.getProperty("IOTLAB_SAMPLE_SOURCE_PROOF_SHA256"),
                "other", "test_rr")).hasMessage("ITS_SOURCE_PROOF_INVALID");
        assertThatThrownBy(() -> SampleLegacyProof.load(path, e.getProperty("IOTLAB_SAMPLE_SOURCE_PROOF_SHA256"),
                "public", "other")).hasMessage("ITS_SOURCE_PROOF_INVALID");
    }
    @Test
    void isolatedPoolLimitsAndTlsCannotFallBack() throws Exception {
        var resources = new SampleResources(new SampleSettings(true, true), config(), source(), emf());
        var pool = (HikariDataSource) resources.dataSource();
        assertThat(pool.getMaximumPoolSize()).isEqualTo(2);
        assertThat(pool.getMinimumIdle()).isZero();
        assertThat(pool.getConnectionTimeout()).isEqualTo(5000);
        assertThat(pool.getConnectionInitSql()).isNull();
        assertThat(pool.getDataSourceProperties()).containsEntry("sslmode", "verify-full")
                .containsEntry("prepareThreshold", "0");
        resources.destroy();
        assertThat(pool.isClosed()).isTrue();
    }
    @Test
    void bootPrimaryDatasourceAndManagerRemainSingleWithSampleWrapperOff() {
        var runner = new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class,
                        DataSourceTransactionManagerAutoConfiguration.class))
                .withBean("sourceCheck", SourceSchemaCheck.class, this::source)
                .withBean("entityManagerFactory", EntityManagerFactory.class, this::emf)
                .withBean("sampleSettings", SampleSettings.class, () -> new SampleSettings(false, true))
                .withUserConfiguration(SampleResources.class)
                .withPropertyValues("spring.datasource.url=jdbc:postgresql://127.0.0.1:1/test_primary",
                        "spring.datasource.username=TEST-primary", "spring.datasource.password=TEST");
        runner.run(c -> {
            assertThat(c).hasNotFailed().hasSingleBean(DataSource.class).hasSingleBean(PlatformTransactionManager.class)
                    .hasSingleBean(SampleResources.class);
            assertThat(c.getBean(DataSource.class)).isInstanceOf(HikariDataSource.class);
            assertThat(c.getBean(SampleResources.class).allocated()).isFalse();
        });
    }

    @Test
    void bootPrimaryRemainsSingleWithSamplePoolOnAndOwnedClose() throws Exception {
        var e = config();
        var runner = new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class,
                        DataSourceTransactionManagerAutoConfiguration.class))
                .withBean("sourceCheck", SourceSchemaCheck.class, this::source)
                .withBean("entityManagerFactory", EntityManagerFactory.class, this::emf)
                .withBean("sampleSettings", SampleSettings.class, () -> new SampleSettings(true, true))
                .withUserConfiguration(SampleResources.class)
                .withPropertyValues("spring.datasource.url=jdbc:postgresql://127.0.0.1:1/test_primary",
                        "spring.datasource.username=TEST-primary", "spring.datasource.password=TEST");
        for (String key : List.of("IOTLAB_SAMPLE_JDBC_URL", "IOTLAB_SAMPLE_USERNAME", "IOTLAB_SAMPLE_PASSWORD",
                "IOTLAB_SAMPLE_SSLROOTCERT", "IOTLAB_SAMPLE_SOURCE_PROOF", "IOTLAB_SAMPLE_SOURCE_PROOF_SHA256")) {
            runner = runner.withPropertyValues(key + "=" + e.getProperty(key));
        }
        var reference = new AtomicReference<HikariDataSource>();
        runner.run(c -> {
            assertThat(c).hasNotFailed().hasSingleBean(DataSource.class)
                    .hasSingleBean(PlatformTransactionManager.class);
            var res = c.getBean(SampleResources.class);
            assertThat(res.allocated()).isTrue();
            assertThat(res.dataSource()).isNotSameAs(c.getBean(DataSource.class));
            assertThat(res.manager).isNotSameAs(c.getBean(PlatformTransactionManager.class));
            reference.set((HikariDataSource) res.dataSource());
        });
        assertThat(reference.get()).isNotNull();
        assertThat(reference.get().isClosed()).isTrue();
    }
}
