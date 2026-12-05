package ctu.project.duricare.knowledge.governance;

import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import ctu.project.duricare.knowledge.publication.config.PublicationConfig;
import ctu.project.duricare.knowledge.publication.config.PublicationSchemaGenerationSafety;
import ctu.project.duricare.knowledge.publication.config.PublicationStartupEnvironment;
import ctu.project.duricare.knowledge.publication.controller.PublicationController;
import ctu.project.duricare.knowledge.publication.controller.PublicationHttpAdvice;
import ctu.project.duricare.knowledge.publication.dto.PublicationDtos;
import ctu.project.duricare.knowledge.publication.exception.PublicationException;
import ctu.project.duricare.knowledge.publication.repository.PublicationRepository;
import ctu.project.duricare.knowledge.publication.service.IPublicationService;
import ctu.project.duricare.knowledge.publication.service.PublicationActivationGate;
import ctu.project.duricare.knowledge.publication.service.PublicationCanonical;
import ctu.project.duricare.knowledge.publication.service.PublicationCodecTestAccess;

import static org.assertj.core.api.Assertions.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PublicationFoundationTest {
    @Test
    void unsupportedMediaTypesAreClientErrorsWithoutInvokingMutationService() throws Exception {
        var calls = new AtomicInteger();
        var service = (IPublicationService) Proxy.newProxyInstance(IPublicationService.class.getClassLoader(),
                new Class<?>[]{IPublicationService.class}, (proxy, method, args) -> {
                    calls.incrementAndGet();
                    throw new AssertionError("Unexpected service invocation");
                });
        var config = new PublicationConfig(true, false, false, false, "TEST-model", "TEST-fixed", 3, "governed",
                "legacy");
        var mvc = MockMvcBuilders.standaloneSetup(new PublicationController(service))
                .setControllerAdvice(new PublicationHttpAdvice(config)).build();
        String id = "10000000-0000-0000-0000-000000000001";
        for (String path : List.of("sources/" + id + "/publications", "publications/" + id + "/retry",
                "publications/" + id + "/revoke", "publication-jobs/" + id + "/retry-cleanup")) {
            for (String media : List.of("text/plain", "application/xml", "application/octet-stream")) {
                var response = mvc.perform(
                        MockMvcRequestBuilders.post("/api/admin/knowledge/" + path).contentType(media).content("{}"))
                        .andReturn().getResponse();
                assertThat(response.getStatus()).as(path + " / " + media).isEqualTo(400);
                assertThat(PublicationCodecTestAccess.JSON.readTree(response.getContentAsByteArray()).path("code")
                        .asString()).isEqualTo("invalid_request");
                assertThat(response.getHeader("Cache-Control")).contains("no-store");
            }
        }
        assertThat(calls.get()).isZero();
    }

    @Test
    void canonicalEncodingPreservesExactTextAndRejectsSurrogatesAndFloats() {
        assertThat(PublicationCanonical.encode("Sầu e\u0301\n\t\"\\"))
                .isEqualTo("\"Sầu e\u0301\\u000a\\u0009\\\"\\\\\"");
        assertThat(PublicationCanonical.encode("😀")).isEqualTo("\"😀\"");
        assertThatThrownBy(() -> PublicationCanonical.encode("\ud800")).isInstanceOf(PublicationException.class);
        assertThatThrownBy(() -> PublicationCanonical.encode("\udc00")).isInstanceOf(PublicationException.class);
        assertThatThrownBy(() -> PublicationCanonical.encode(1.1)).isInstanceOf(IllegalArgumentException.class);
        assertThat(PublicationCanonical.hash("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void allFlagsOffPermitNoProviderConfigurationAndRejectApi() {
        var config = new PublicationConfig(false, false, false, false, "", "", 0, "governed", "legacy");
        config.afterPropertiesSet();
        assertThatThrownBy(config::requireApi).isInstanceOfSatisfying(PublicationException.class,
                e -> assertThat(e.code()).isEqualTo("publication_disabled"));
    }

    @Test
    void apiRequiresExplicitFingerprintAndDistinctCollection() {
        assertThatThrownBy(
                () -> new PublicationConfig(true, false, false, false, "", "", 0, "same", "same").afterPropertiesSet())
                .isInstanceOf(PublicationException.class);
        var config = new PublicationConfig(true, false, false, false, "TEST-model", "TEST-fixed", 3, "governed",
                "legacy");
        config.afterPropertiesSet();
        assertThat(config.fingerprint().dimension()).isEqualTo(3);
    }

    @ParameterizedTest
    @ValueSource(strings = {"activation", "reader"})
    void unavailableFutureRuntimeFlagsFailStartup(String flag) {
        assertThatThrownBy(() -> new PublicationConfig(true, flag.equals("worker"), flag.equals("activation"),
                flag.equals("reader"), "TEST", "TEST", 3, "governed", "legacy").afterPropertiesSet())
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void workerRequiresApiButItsConfigDoesNotInventProviderOrGateAvailability() {
        assertThatThrownBy(
                () -> new PublicationConfig(false, true, false, false, "TEST", "TEST", 3, "governed", "legacy")
                        .afterPropertiesSet())
                .isInstanceOf(IllegalStateException.class);
        new PublicationConfig(true, true, false, false, "TEST", "TEST", 3, "governed", "legacy").afterPropertiesSet();
        assertThat(new PublicationActivationGate().permitsActivation()).isFalse();
        // Actual worker startup additionally requires the authenticated bridge and explicit adapters.
    }

    @ParameterizedTest
    @ValueSource(strings = {"update", "create", "create-drop", "drop", "create-only"})
    void automaticHibernateDdlRejectedEvenWhenMetadataDisabled(String value) {
        assertThatThrownBy(() -> new PublicationSchemaGenerationSafety("never")
                .customize(new HashMap<>(Map.of("hibernate.hbm2ddl.auto", value))))
                .isInstanceOf(IllegalStateException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"jakarta.persistence.schema-generation.database.action",
            "javax.persistence.schema-generation.database.action",
            "jakarta.persistence.schema-generation.scripts.action",
            "javax.persistence.schema-generation.scripts.action"})
    void jpaAutoDdlVariantsRejected(String key) {
        assertThatThrownBy(() -> new PublicationSchemaGenerationSafety("never")
                .customize(new HashMap<>(Map.of("hibernate.hbm2ddl.auto", "validate", key, "create"))))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void sqlInitOverrideRejectedAndValidateAccepted() {
        new PublicationSchemaGenerationSafety("never")
                .customize(new HashMap<>(Map.of("hibernate.hbm2ddl.auto", "validate")));
        assertThatThrownBy(() -> new PublicationSchemaGenerationSafety("always").customize(new HashMap<>()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void receiptReplayDoesNotAlterOriginalSnapshot() {
        var now = Instant.parse("2026-10-30T00:00:00Z");
        var r = new PublicationDtos.Receipt(UUID.randomUUID(), "PUBLISH", now, false,
                new PublicationDtos.Head(UUID.randomUUID(), 1, 1, null, null, now), null, null);
        assertThat(r.replay().replayed()).isTrue();
        assertThat(r.replayed()).isFalse();
        assertThat(r.replay().head()).isEqualTo(r.head());
        assertThat(PublicationCodecTestAccess.JSON.readValue(PublicationCodecTestAccess.JSON.writeValueAsString(r),
                PublicationDtos.Receipt.class)).isEqualTo(r);
    }

    @Test
    void environmentGuardRejectsSqlInitBeforeApplicationContextExists() {
        var environment = new MockEnvironment().withProperty("spring.sql.init.mode", "always");
        assertThatThrownBy(() -> new PublicationStartupEnvironment().postProcessEnvironment(environment, null))
                .isInstanceOf(IllegalStateException.class);
        new PublicationStartupEnvironment().postProcessEnvironment(new MockEnvironment(), null);
    }

    @Test
    void exactApprovedPacketGoldenFixturesMatchWithoutUnicodeNormalization() throws Exception {
        try (var input = getClass().getResourceAsStream("/publication-hash-examples.json")) {
            var root = PublicationCodecTestAccess.JSON.readTree(input);
            for (var example : root.path("examples")) {
                var projection = PublicationRepository.map(example.path("projection").toString());
                String canonical = PublicationCanonical.encode(projection);
                assertThat(canonical).isEqualTo(example.path("canonicalManifest").asString());
                assertThat(PublicationCanonical.hash(canonical)).isEqualTo(example.path("manifestHash").asString());
            }
        }
    }
}
