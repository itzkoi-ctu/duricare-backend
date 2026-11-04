package ctu.project.DuriCare.knowledge.governance;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import static org.assertj.core.api.Assertions.*;

/** Reviewer-only offline probes. No actual remote file/provider is opened. */
class ReviewerBindingManifestBoundaryTest {
    @TempDir Path dir;
    PublicationBindingTest fixture;

    @BeforeEach void setup() {
        fixture=new PublicationBindingTest();
        fixture.dir=dir;
        fixture.setup();
    }
    @AfterEach void close() {fixture.close();}

    @Test void wellFormedLocalAcceptanceRecordConstructsBindings() throws Exception {
        fixture.context(PublicationBindingTest.syntheticManifest(),
                "knowledge.publication.api-enabled=true", "knowledge.publication.worker-enabled=true")
                .run(c->assertThat(c).hasNotFailed());
    }

    @Test void trailingJsonDocumentMustNotBeIgnored() throws Exception {
        String bytes=PublicationCanonical.JSON.writeValueAsString(PublicationBindingTest.syntheticManifest())
                +"\n{\"providerStatus\":\"UNKNOWN\"}";
        var path=dir.resolve("TEST-concatenated.json");Files.writeString(path,bytes);
        fixture.context(PublicationBindingTest.syntheticManifest(),
                "knowledge.publication.api-enabled=true", "knowledge.publication.worker-enabled=true",
                "knowledge.publication.bindings.manifest-location="+path.toUri(),
                "knowledge.publication.bindings.manifest-sha256="+PublicationCanonical.hash(bytes))
                .run(c->{record("trailing-json",c.getStartupFailure()!=null,0);assertThat(c).hasFailed();});
    }

    @Test void networkAuthorityFileUriMustBeRejectedBeforeResourceLookup() throws Exception {
        String remote="file://TEST-remote.invalid/share/acceptance.json";
        String bytes=PublicationCanonical.JSON.writeValueAsString(PublicationBindingTest.syntheticManifest());
        AtomicInteger remoteLoads=new AtomicInteger();
        var runner=fixture.context(PublicationBindingTest.syntheticManifest(),
                "knowledge.publication.api-enabled=true", "knowledge.publication.worker-enabled=true",
                "knowledge.publication.bindings.manifest-location="+remote,
                "knowledge.publication.bindings.manifest-sha256="+PublicationCanonical.hash(bytes))
                .withInitializer(c->((GenericApplicationContext)c).setResourceLoader(new DefaultResourceLoader(){
                    @Override public Resource getResource(String location) {
                        if (remote.equals(location)) {
                            remoteLoads.incrementAndGet();
                            return new ByteArrayResource(bytes.getBytes(StandardCharsets.UTF_8));
                        }
                        return super.getResource(location);
                    }
                }));
        runner.run(c->{
            record("remote-file-authority",c.getStartupFailure()!=null,remoteLoads.get());
            assertThat(c).as("remote file authority must fail before accessing ResourceLoader").hasFailed();
            assertThat(remoteLoads.get()).isZero();
        });
    }

    private static void record(String name,boolean rejected,int lookups) {
        try {
            Path out=Path.of("target/reviewer-probes");Files.createDirectories(out);
            Files.writeString(out.resolve(name+".json"),PublicationCanonical.JSON.writeValueAsString(
                    Map.of("probe",name,"startupRejected",rejected,"remoteResourceLookups",lookups,
                            "realNetworkCalls",0,"scope","synthetic resource loader, fake credentials, mocked schema/vector")));
        } catch(Exception e) {throw new RuntimeException(e);}
    }
}
