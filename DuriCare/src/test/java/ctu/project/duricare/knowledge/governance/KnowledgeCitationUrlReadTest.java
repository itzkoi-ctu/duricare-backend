package ctu.project.duricare.knowledge.governance;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.jdbc.core.JdbcTemplate;

import ctu.project.duricare.knowledge.governance.dto.OriginDeclaration;
import ctu.project.duricare.knowledge.governance.service.KnowledgeCitationReader;
import ctu.project.duricare.knowledge.governance.service.OriginService;
import ctu.project.duricare.knowledge.publication.config.PublicationConfig;
import ctu.project.duricare.knowledge.publication.dto.PublicationDtos;
import ctu.project.duricare.knowledge.publication.repository.PublicationRepository;
import ctu.project.duricare.knowledge.publication.repository.PublicationSchema;
import ctu.project.duricare.knowledge.publication.service.PublicationCodecTestAccess;
import ctu.project.duricare.knowledge.publication.service.PublicationWorkerVerification;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedKnowledgeCandidate;
import ctu.project.duricare.knowledge.retrieval.repository.GovernedKnowledgeRepository;

import static ctu.project.duricare.knowledge.publication.service.PublicationCanonical.encode;
import static ctu.project.duricare.knowledge.publication.service.PublicationCanonical.hash;
import static ctu.project.duricare.knowledge.publication.service.PublicationCanonical.object;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.startsWith;
import static org.mockito.Mockito.when;

/** Synthetic authoritative-row adapter: no SQL, URL fetch or publication-write acceptance claim. */
class KnowledgeCitationUrlReadTest {
    @ParameterizedTest
    @CsvSource({"HTTPS://example.invalid/Exact?Q=AbC,LEGACY", "HtTpS://example.invalid/Exact?Q=AbC,LEGACY",
            "https://example.invalid/Exact?Q=AbC,LEGACY", "HTTPS://example.invalid/Exact?Q=AbC,EXTERNAL_REFERENCE",
            "HtTpS://example.invalid/Exact?Q=AbC,EXTERNAL_REFERENCE",
            "https://example.invalid/Exact?Q=AbC,EXTERNAL_REFERENCE",
            "HTTPS://example.invalid/Exact?Q=AbC,EXPERT_AUTHORED",
            "HtTpS://example.invalid/Exact?Q=AbC,EXPERT_AUTHORED",
            "https://example.invalid/Exact?Q=AbC,EXPERT_AUTHORED"})
    void retainedUrlsTraverseRetrievalFreshHistoryAndExactPassageWithoutRewriting(String url, String kind) {
        UUID source = UUID.randomUUID(), revision = UUID.randomUUID(), publication = UUID.randomUUID(),
                run = UUID.randomUUID(), chunk = UUID.randomUUID();
        var c = object("chunkId", chunk.toString(), "position", 0, "chunkTitle", "TEST chunk", "topic", "GENERAL",
                "stage", null, "content", "TEST exact text", "locator", "TEST p1");
        var manifest = object("sourceId", source.toString(), "revisionId", revision.toString(), "revisionNumber", 1,
                "sourceTitle", "TEST title", "sourceUrl", url, "year", 2026, "edition", null, "assessedTier", "C",
                "tierPolicyVersion", "DURI-1B-v1", "chunks", List.of(c));
        var fingerprint = new PublicationDtos.Fingerprint(1, "TEST-model", "TEST-revision", 3, "COSINE",
                "TEST-collection");
        String manifestHash = hash(encode(manifest));
        String fingerprintHash = hash("DURI-PUB-FINGERPRINT-1\n" + encode(PublicationConfig.projection(fingerprint)));
        var row = new LinkedHashMap<String, Object>();
        row.put("id", publication);
        row.put("run_id", run);
        row.put("accepted_run_id", run);
        row.put("source_id", source);
        row.put("revision_id", revision);
        row.put("revision_number", 1);
        row.put("generation", 1L);
        row.put("manifest", PublicationCodecTestAccess.JSON.writeValueAsString(manifest));
        row.put("manifest_hash", manifestHash);
        row.put("fingerprint",
                PublicationCodecTestAccess.JSON.writeValueAsString(PublicationConfig.projection(fingerprint)));
        row.put("fingerprint_hash", fingerprintHash);
        if (kind.equals("LEGACY")) {
            row.put("origin_public", null);
            row.put("origin_legacy", manifestHash);
        } else {
            var declaration = new OriginDeclaration(OriginDeclaration.OriginClass.valueOf(kind),
                    OriginDeclaration.AuthorState.NAMED, "TEST public name", true, true, "TEST evidence",
                    "TEST permission", null);
            row.put("origin_public",
                    PublicationCodecTestAccess.JSON.writeValueAsString(declaration.publicProjection()));
            row.put("origin_hash", declaration.originHash());
            row.put("origin_legacy", null);
        }
        var jdbc = new JdbcTemplate() {
            @Override
            public <T> T queryForObject(String sql, Class<T> type, Object... args) {
                if (type == Integer.class) {
                    return type.cast(4);
                }
                throw new AssertionError("Unexpected query");
            }
            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                // Recognize the publication projection in direct and materialized-CTE reads.
                return sql.contains("SELECT p.*") && sql.contains("FROM public.knowledge_publication")
                        ? List.of(row) : List.of();
            }
        };
        var config = mock(PublicationConfig.class);
        when(config.fingerprint()).thenReturn(fingerprint);
        var repository = new GovernedKnowledgeRepository(new PublicationRepository(jdbc, "public"),
                mock(PublicationSchema.class), config);
        repository.configureOrigins(new OriginService(jdbc, "public"));
        var payload = PublicationWorkerVerification.payload(publication, run, 1, manifest, c, manifestHash,
                fingerprintHash);
        var candidate = new GovernedKnowledgeCandidate(PublicationWorkerVerification.pointId(publication, run, chunk),
                .95, payload);
        var hits = repository.validate(List.of(candidate), null, null);
        assertThat(hits).hasSize(1);
        assertThat(hits.get(0).sourceUrl()).isEqualTo(url);
        var collector = new GovernedEvidence();
        collector.accept(hits);
        assertThat(repository.snapshotsMatch(collector)).isTrue();
        String bundle = PublicationCodecTestAccess.JSON.writeValueAsString(collector.bundle(Instant.EPOCH));
        if (kind.equals("LEGACY")) {
            bundle = PublicationCodecTestAccess.JSON.writeValueAsString(Map.of("schemaVersion", 1, "gateVersion",
                    GovernedEvidence.GATE_VERSION, "references", collector.references()));
        }
        var reader = new KnowledgeCitationReader(repository);
        UUID conversation = UUID.randomUUID();
        var fresh = reader.envelope(bundle, conversation, 122L);
        assertThat(fresh.status()).isEqualTo(kind.equals("LEGACY") ? "LEGACY_REFERENCE" : "VERIFIED_CONTEXT");
        assertThat(fresh.groups()).hasSize(1);
        assertThat(fresh.groups().get(0).sourceUrl()).isEqualTo(url);
        assertThat(reader.envelope(bundle, conversation, 122L)).isEqualTo(fresh);
        var passage = reader.passage(bundle, fresh.groups().get(0).citationId(), chunk);
        assertThat(passage.content()).isEqualTo("TEST exact text");
        assertThat(passage.contentHash()).isEqualTo(hash("TEST exact text"));
        assertThat(
                PublicationCodecTestAccess.JSON.readTree(row.get("manifest").toString()).path("sourceUrl").asString())
                .isEqualTo(url);
        assertThat(row.get("manifest_hash")).isEqualTo(manifestHash);
    }
}
