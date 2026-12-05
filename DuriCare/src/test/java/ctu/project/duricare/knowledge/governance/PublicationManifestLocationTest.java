package ctu.project.duricare.knowledge.governance;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.Resource;

import ctu.project.duricare.knowledge.publication.service.PublicationCanonical;
import ctu.project.duricare.knowledge.publication.service.PublicationCodecTestAccess;

import static org.assertj.core.api.Assertions.assertThat;

/** Synthetic resource loader only; no remote path is resolved or opened. */
class PublicationManifestLocationTest {
    @TempDir
    Path dir;
    PublicationBindingTest fixture;
    @BeforeEach
    void setup() {
        fixture = new PublicationBindingTest();
        fixture.dir = dir;
        fixture.setup();
    }
    @AfterEach
    void close() {
        fixture.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"file://TEST-remote.invalid/share/acceptance.json",
            "file://localhost/share/acceptance.json", "file:////TEST-remote.invalid/share/acceptance.json",
            "file://///TEST-remote.invalid/share/acceptance.json",
            "file:/\\\\TEST-remote.invalid/share/acceptance.json",
            "file:\\\\TEST-remote.invalid\\share\\acceptance.json",
            "file:///%2FTEST-remote.invalid/share/acceptance.json",
            "file:/%2fTEST-remote.invalid/share/acceptance.json",
            "file:/%5c%5cTEST-remote.invalid/share/acceptance.json",
            "file:/%255c%255cTEST-remote.invalid/share/acceptance.json",
            "file:///C:%5cTEST-remote.invalid/share/acceptance.json", "file:///%43%3a/TEST/acceptance.json",
            "file:acceptance.json", "file:C:/TEST/acceptance.json", "file:///C:relative/acceptance.json",
            "file:///TEST/../acceptance.json", "file:///%2e%2e/acceptance.json", "file:///TEST/./acceptance.json",
            "file:///TEST/acceptance.json?network=true", "file:///TEST/acceptance.json#fragment",
            "file:///TEST/%00acceptance.json", "file:///TEST/%0aacceptance.json", "file:///TEST/%zz.json",
            "classpath://TEST-remote.invalid/acceptance.json", "classpath:\\\\TEST-remote.invalid\\acceptance.json",
            "classpath:https://TEST-remote.invalid/acceptance.json", "classpath:../acceptance.json",
            "classpath:/TEST/%2facceptance.json", "classpath:", "https://TEST-remote.invalid/acceptance.json",
            "jar:file:///TEST/acceptance.jar!/record.json", "file://user@TEST-remote.invalid/share/acceptance.json"})
    void refusesNetworkAndAmbiguousLocationsBeforeAnyResourceLookup(String location) throws Exception {
        exercise(location, false);
    }

    @ParameterizedTest
    @ValueSource(strings = {"file:///E:/TEST-local/acceptance.json", "file:/E:/TEST-local/acceptance.json",
            "file:///tmp/TEST-local/acceptance.json", "file:/tmp/TEST-local/acceptance.json",
            "file:///E:/TEST%20local/acceptance.json", "file:///tmp/TEST-%C4%91/acceptance.json",
            "classpath:TEST/acceptance.json", "classpath:/TEST/acceptance.json"})
    void permitsPortableLocalLocationsWithExactlyOneManifestRead(String location) throws Exception {
        exercise(location, true);
    }

    private void exercise(String location, boolean allowed) throws Exception {
        String text = PublicationCodecTestAccess.JSON.writeValueAsString(PublicationBindingTest.syntheticManifest());
        AtomicInteger lookups = new AtomicInteger(), reads = new AtomicInteger();
        fixture.context(PublicationBindingTest.syntheticManifest(), "knowledge.publication.api-enabled=true",
                "knowledge.publication.worker-enabled=true",
                "knowledge.publication.bindings.manifest-location=" + location,
                "knowledge.publication.bindings.manifest-sha256=" + PublicationCanonical.hash(text))
                .withInitializer(c -> ((GenericApplicationContext) c).setResourceLoader(new DefaultResourceLoader() {
                    @Override
                    public Resource getResource(String requested) {
                        if (location.equals(requested)) {
                            lookups.incrementAndGet();
                            return new ByteArrayResource(text.getBytes(StandardCharsets.UTF_8)) {
                                @Override
                                public InputStream getInputStream() throws IOException {
                                    reads.incrementAndGet();
                                    return super.getInputStream();
                                }
                            };
                        }
                        return super.getResource(requested);
                    }
                })).run(c -> {
                    if (allowed) {
                        assertThat(c).hasNotFailed();
                    } else {
                        assertThat(c).hasFailed().getFailure()
                                .hasRootCauseMessage("PUBLICATION_PROVIDER_BINDING_NOT_READY:MANIFEST_REQUIRED");
                    }
                    assertThat(lookups.get()).isEqualTo(allowed ? 1 : 0);
                    assertThat(reads.get()).isEqualTo(allowed ? 1 : 0);
                    fixture.noProviderCalls();
                });
    }
}
