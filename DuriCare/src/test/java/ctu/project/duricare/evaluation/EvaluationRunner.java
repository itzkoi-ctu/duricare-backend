package ctu.project.duricare.evaluation;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.ai.document.Document;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import tools.jackson.databind.JsonNode;

import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.knowledge.publication.config.PublicationConfig;
import ctu.project.duricare.knowledge.publication.dto.PublicationDtos;
import ctu.project.duricare.knowledge.publication.repository.PublicationSchema;
import ctu.project.duricare.knowledge.retrieval.config.GovernedRetrievalRuntime;
import ctu.project.duricare.knowledge.retrieval.config.KnowledgeProperties;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedKnowledgeCandidate;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeHit;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeProvenance;
import ctu.project.duricare.knowledge.retrieval.port.GovernedQueryPort;
import ctu.project.duricare.knowledge.retrieval.repository.GovernedEvidenceSchema;
import ctu.project.duricare.knowledge.retrieval.repository.GovernedKnowledgeRepository;
import ctu.project.duricare.knowledge.retrieval.service.GovernedGateService;
import ctu.project.duricare.knowledge.retrieval.service.GovernedRetrievalService;

import static ctu.project.duricare.evaluation.EvaluationPacket.BASE;
import static ctu.project.duricare.evaluation.EvaluationPacket.JSON;
import static ctu.project.duricare.evaluation.EvaluationPacket.Packet;
import static ctu.project.duricare.evaluation.EvaluationPacket.array;
import static ctu.project.duricare.evaluation.EvaluationPacket.check;
import static ctu.project.duricare.evaluation.EvaluationPacket.hash;
import static ctu.project.duricare.evaluation.EvaluationPacket.integer;
import static ctu.project.duricare.evaluation.EvaluationPacket.read;
import static ctu.project.duricare.evaluation.EvaluationPacket.text;
import static ctu.project.duricare.evaluation.EvaluationPacket.uuid;
import static ctu.project.duricare.evaluation.EvaluationPacket.validate;
import static ctu.project.duricare.evaluation.EvaluationPacket.vector;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.matches;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyCollection;
import static org.mockito.Mockito.anyList;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.matches;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Test-classpath-only runner. Production retrieval/ranking/Gates A-B; synthetic
 * port and authoritative-row double. No HTTP, SDK, Spring context or datasource. */
public final class EvaluationRunner {
    private EvaluationRunner() {
    }

    static final class Transactions extends AbstractPlatformTransactionManager {
        @Override
        protected Object doGetTransaction() {
            return new Object();
        }
        @Override
        protected void doBegin(Object tx, TransactionDefinition d) {
        }
        @Override
        protected void doCommit(DefaultTransactionStatus s) {
        }
        @Override
        protected void doRollback(DefaultTransactionStatus s) {
        }
    }

    static final class Fixture {
        final Packet packet;
        final KnowledgeProperties properties = new KnowledgeProperties();
        final GovernedKnowledgeRepository rows = mock(GovernedKnowledgeRepository.class);
        final GovernedEvidenceSchema schema = mock(GovernedEvidenceSchema.class);
        final GovernedGateService gates = new GovernedGateService(rows, schema, new Transactions());
        final FrozenPort port;
        final GovernedRetrievalService retrieval;
        final Map<UUID, JsonNode> documents = new LinkedHashMap<>();
        final Map<UUID, KnowledgeHit> hits = new LinkedHashMap<>();
        final Set<String> excluded = new HashSet<>();
        boolean pgUnavailable;

        Fixture(Packet packet, JsonNode question) {
            this.packet = packet;
            var part = text(packet.splits().get("assignments"), text(question, "id"));
            var sources = new HashSet<String>();
            for (var q : array(packet.questions(), "items", 128)) {
                if (part.equals(text(packet.splits().get("assignments"), text(q, "id")))) {
                    array(q, "sourceIds", 256).forEach(n -> sources.add(n.asText()));
                }
            }
            for (var c : array(packet.corpus(), "chunks", 256)) {
                if (!sources.contains(text(c, "sourceId"))) {
                    continue;
                }
                UUID point = UUID.nameUUIDFromBytes(text(c, "id").getBytes(StandardCharsets.UTF_8));
                documents.put(point, c);
                var ref = new KnowledgeProvenance("GOVERNED", uuid("pub:" + text(c, "revisionId")),
                        uuid("run:" + text(c, "revisionId")), UUID.fromString(text(c, "sourceId")),
                        UUID.fromString(text(c, "revisionId")), 1, UUID.fromString(text(c, "chunkId")),
                        text(c, "locator"), hash(text(c, "revisionId").getBytes(StandardCharsets.UTF_8)),
                        text(c, "contentHash"), "DURI-1B-v1");
                hits.put(point, new KnowledgeHit(ref.hitId(), text(c, "content"), text(c, "title"),
                        KnowledgeEntry.Tier.valueOf(text(c, "tier")), null, 0, 0, 0, ref));
            }
            port = new FrozenPort(this, question);
            var factory = new DefaultListableBeanFactory();
            factory.registerSingleton("frozenSynthetic", port);
            var config = new PublicationConfig(true, false, false, true, "TEST-synthetic", "TEST-fixed-1", 3,
                    "TEST-governed", "TEST-legacy");
            var runtime = new GovernedRetrievalRuntime(true, 8, config, mock(PublicationSchema.class), schema,
                    properties, factory.getBeanProvider(GovernedQueryPort.class));
            retrieval = new GovernedRetrievalService(runtime, rows, gates, properties);
            when(rows.validate(anyList(), any(), any())).thenAnswer(inv -> {
                if (pgUnavailable) {
                    throw new IllegalStateException("TEST_PG_UNAVAILABLE");
                }
                List<GovernedKnowledgeCandidate> candidates = inv.getArgument(0);
                var result = new ArrayList<KnowledgeHit>();
                for (var c : candidates) {
                    var doc = documents.get(c.pointId());
                    if (doc == null || !active(doc) || !port.matches(doc, inv.getArgument(1), inv.getArgument(2))) {
                        continue;
                    }
                    var h = hits.get(c.pointId());
                    result.add(new KnowledgeHit(h.id(), h.content(), h.sourceName(), h.tier(), h.sourceUrl(), c.score(),
                            0, 0, h.provenance()));
                }
                return result;
            });
            when(rows.validReferences(anyCollection())).thenAnswer(inv -> {
                if (pgUnavailable) {
                    throw new IllegalStateException("TEST_PG_UNAVAILABLE");
                }
                Collection<KnowledgeProvenance> refs = inv.getArgument(0);
                return refs.stream().filter(this::eligible).collect(Collectors.toSet());
            });
            when(rows.eligible(anyCollection())).thenAnswer(inv -> {
                if (pgUnavailable) {
                    throw new IllegalStateException("TEST_PG_UNAVAILABLE");
                }
                Collection<KnowledgeProvenance> refs = inv.getArgument(0);
                return refs.stream().allMatch(this::eligible);
            });
            when(rows.citations(anyCollection())).thenAnswer(inv -> {
                Collection<KnowledgeProvenance> refs = inv.getArgument(0);
                return "\nTEST deterministic citations\n"
                        + refs.stream().map(ref -> ref.sourceId() + "|" + ref.revisionId() + "|" + ref.chunkId() + "|"
                                + ref.locator() + "|" + ref.contentHash()).collect(Collectors.joining("\n"));
            });
        }

        boolean active(JsonNode doc) {
            return text(doc, "state").equals("ACTIVE") && !excluded.contains(text(doc, "id"));
        }
        boolean eligible(KnowledgeProvenance ref) {
            return documents.entrySet().stream()
                    .anyMatch(e -> active(e.getValue()) && hits.get(e.getKey()).provenance().equals(ref));
        }
        String fixtureId(KnowledgeHit h) {
            if (h.provenance() == null) {
                return h.id();
            }
            return documents.entrySet().stream().filter(e -> hits.get(e.getKey()).provenance().equals(h.provenance()))
                    .map(e -> text(e.getValue(), "id")).findFirst().orElseThrow();
        }
    }

    static UUID uuid(String value) {
        return UUID.nameUUIDFromBytes(value.getBytes(StandardCharsets.UTF_8));
    }

    static final class FrozenPort implements GovernedQueryPort {
        final Fixture fixture;
        final JsonNode question;
        int embeddings, legacyCalls;
        final List<Integer> limits = new ArrayList<>();
        boolean vectorUnavailable, legacyUnavailable;
        int malformedPrefix;
        FrozenPort(Fixture fixture, JsonNode question) {
            this.fixture = fixture;
            this.question = question;
        }
        public PublicationDtos.Fingerprint fingerprint() {
            return new PublicationDtos.Fingerprint(1, "TEST-synthetic", "TEST-fixed-1", 3, "COSINE", "TEST-governed");
        }
        public float[] embed(String query) {
            check(query.equals(text(question, "question")), "FROZEN_QUERY_MISMATCH");
            embeddings++;
            return floats(question.get("vector"));
        }
        boolean matches(JsonNode doc, GrowthStage stage, KnowledgeEntry.Topic topic) {
            return (topic == null || topic.name().equals(text(doc, "topic")))
                    && (stage == null || doc.get("stage").isNull() || stage.name().equals(text(doc, "stage")));
        }
        List<Map.Entry<UUID, JsonNode>> ordered(float[] vector, GrowthStage stage, KnowledgeEntry.Topic topic,
                String origin) {
            return fixture.documents.entrySet().stream()
                    .filter(e -> text(e.getValue(), "origin").equals(origin) && matches(e.getValue(), stage, topic))
                    .sorted(Comparator.<Map.Entry<UUID, JsonNode>>comparingDouble(
                            e -> cosine(vector, floats(e.getValue().get("vector")))).reversed()
                            .thenComparing(e -> e.getKey().toString()))
                    .toList();
        }
        public List<Document> legacy(float[] vector, GrowthStage stage, KnowledgeEntry.Topic topic, int limit) {
            legacyCalls++;
            if (legacyUnavailable) {
                throw new IllegalStateException("TEST_LEGACY_UNAVAILABLE");
            }
            return ordered(vector, stage, topic, "LEGACY").stream().limit(limit).map(e -> {
                var d = e.getValue();
                return Document.builder().id(text(d, "id")).text(text(d, "content"))
                        .metadata(Map.of("id", text(d, "id"), "sourceName", text(d, "title"), "tier", text(d, "tier")))
                        .score(cosine(vector, floats(d.get("vector")))).build();
            }).toList();
        }
        public List<GovernedKnowledgeCandidate> governed(float[] v, GrowthStage s, KnowledgeEntry.Topic t, int l) {
            throw new UnsupportedOperationException("RAW_PAGE_ONLY");
        }
        public Page governedPage(float[] vector, GrowthStage stage, KnowledgeEntry.Topic topic, int limit) {
            limits.add(limit);
            if (vectorUnavailable) {
                throw new IllegalStateException("TEST_VECTOR_UNAVAILABLE");
            }
            var points = new ArrayList<Point>();
            for (int i = 0; i < malformedPrefix; i++) {
                points.add(new Point("foreign:" + i, null));
            }
            for (var e : ordered(vector, stage, topic, "GOVERNED")) {
                var d = e.getValue();
                if (text(d, "state").equals("MALFORMED")) {
                    points.add(new Point("bad:" + e.getKey(), null));
                } else {
                    points.add(new Point("uuid:" + e.getKey(), new GovernedKnowledgeCandidate(e.getKey(),
                            cosine(vector, floats(d.get("vector"))), Map.of("fixtureId", text(d, "id")))));
                }
            }
            return new Page(points.stream().limit(limit).toList());
        }
    }

    static float[] floats(JsonNode values) {
        float[] v = new float[values.size()];
        for (int i = 0; i < v.length; i++) {
            v[i] = (float) values.get(i).doubleValue();
        }
        return v;
    }
    static double cosine(float[] a, float[] b) {
        double dot = 0, aa = 0, bb = 0;
        for (int i = 0; i < a.length; i++) {
            dot += (double) a[i] * b[i];
            aa += (double) a[i] * a[i];
            bb += (double) b[i] * b[i];
        }
        return dot / Math.sqrt(aa * bb);
    }
    static GrowthStage stage(JsonNode q) {
        return q.get("stage").isNull() ? null : GrowthStage.valueOf(text(q, "stage"));
    }
    static KnowledgeEntry.Topic topic(JsonNode q) {
        return q.get("topic").isNull() ? null : KnowledgeEntry.Topic.valueOf(text(q, "topic"));
    }

    public static Map<String, Object> execute(Packet p, Path out) throws Exception {
        var initial = read(p.root());
        check(p.hashes().equals(initial.hashes()) && p.corpus().equals(initial.corpus())
                && p.questions().equals(initial.questions()) && p.splits().equals(initial.splits())
                && p.gold().equals(initial.gold()) && p.protocol().equals(initial.protocol()), "IN_MEMORY_INPUT_DRIFT");
        validate(p);
        check(!Files.exists(out), "NEW_OUTPUT_REQUIRED");
        var results = new ArrayList<Map<String, Object>>();
        for (var q : array(p.questions(), "items", 128)) {
            var f = new Fixture(p, q);
            var pool = f.retrieval.pool(text(q, "question"), stage(q), topic(q));
            for (var mode : KnowledgeProperties.Mode.values()) {
                var selected = f.retrieval.rank(pool, mode);
                var evidence = new GovernedEvidence();
                evidence.accept(selected);
                String answer = f.gates.admitAnswer(evidence,
                        selected.isEmpty() ? "TEST no evidence" : "TEST deterministic evidence only");
                var hitRows = new ArrayList<Map<String, Object>>();
                for (var h : selected) {
                    var r = new LinkedHashMap<String, Object>();
                    r.put("id", f.fixtureId(h));
                    r.put("productionHitId", h.id());
                    r.put("similarity", h.similarity());
                    r.put("tierWeight", h.tierWeight());
                    r.put("finalScore", h.finalScore());
                    r.put("provenance", h.provenance());
                    hitRows.add(r);
                }
                var r = new LinkedHashMap<String, Object>();
                r.put("questionId", text(q, "id"));
                r.put("mode", mode.name());
                r.put("split", text(p.splits().get("assignments"), text(q, "id")));
                r.put("poolIds", pool.hits().stream().map(f::fixtureId).toList());
                r.put("hits", hitRows);
                r.put("diagnostic", pool.diagnostic());
                r.put("frozenQueryReads", f.port.embeddings);
                r.put("legacyCalls", f.port.legacyCalls);
                r.put("governedPageLimits", List.copyOf(f.port.limits));
                r.put("answer", answer);
                r.put("noAnswer", selected.isEmpty());
                r.put("citationIdentityMatch", selected.stream().filter(h -> h.provenance() != null).allMatch(h -> {
                    var ref = h.provenance();
                    return answer.contains(ref.sourceId().toString()) && answer.contains(ref.revisionId().toString())
                            && answer.contains(ref.chunkId().toString()) && answer.contains(ref.locator())
                            && answer.contains(ref.contentHash());
                }));
                r.put("metrics", EvaluationMetrics.score(selected.stream().map(f::fixtureId).toList(), null,
                        integer(p.protocol(), "k", 1, 3)));
                r.put("entailment", "NOT ASSESSED");
                r.put("qualityAcceptance", "NOT_GRANTED");
                results.add(r);
            }
            check(f.port.embeddings == 1 && f.port.legacyCalls == 1 && f.port.limits.size() <= 4
                    && pool.diagnostic().distinctPoints() <= 64, "BUDGET_REGRESSION");
        }
        // Verify byte binding again before persisting results. Refuse source-data
        // drift rather than attach old hashes to a changed corpus.
        var reloaded = read(p.root());
        check(p.hashes().equals(reloaded.hashes()), "INPUT_CHANGED_DURING_RUN");
        Files.createDirectories(out.toAbsolutePath().getParent());
        Files.createDirectory(out);
        var report = new LinkedHashMap<String, Object>();
        report.put("format", "DURI-EVAL-RESULTS-1");
        report.put("scope", "SYNTHETIC_FUNCTIONAL_NOT_QUALITY_EVALUATION");
        report.put("backendBase", BASE);
        report.put("inputHashes", new TreeMap<>(p.hashes()));
        report.put("productionLogic", List.of("GovernedRetrievalRuntime", "GovernedRetrievalService.pool/rank",
                "GovernedGateService.acceptSelected/admitAnswer", "GovernedEvidence"));
        report.put("doubles", List.of("frozen in-memory vector port", "synthetic authoritative row state",
                "no-op transaction manager; PG atomicity tested separately"));
        report.put("realProviderCalls", 0);
        report.put("qualityMetrics", "NOT RUN — UNLABELED");
        report.put("entailment", "NOT ASSESSED");
        report.put("latency", "NOT MEASURED");
        report.put("results", results);
        Files.writeString(out.resolve("results.json"),
                JSON.writerWithDefaultPrettyPrinter().writeValueAsString(report) + "\n");
        var csv = new StringBuilder(
                "questionId,mode,split,rank,fixtureId,similarity,finalScore,labelStatus,recall,mrr,ndcg\n");
        for (var r : results) {
            @SuppressWarnings("unchecked")
            var rows = (List<Map<String, Object>>) r.get("hits");
            if (rows.isEmpty()) {
                csv.append(csv(r.get("questionId"))).append(',').append(r.get("mode")).append(',')
                        .append(r.get("split")).append(",0,,,,UNLABELED,,,\n");
            }
            for (int i = 0; i < rows.size(); i++) {
                var h = rows.get(i);
                csv.append(csv(r.get("questionId"))).append(',').append(r.get("mode")).append(',')
                        .append(r.get("split")).append(',').append(i + 1).append(',').append(csv(h.get("id")))
                        .append(',').append(h.get("similarity")).append(',').append(h.get("finalScore"))
                        .append(",UNLABELED,,,\n");
            }
        }
        Files.writeString(out.resolve("results.csv"), csv);
        return report;
    }
    static String csv(Object value) {
        String s = value.toString();
        if (s.matches("^[=+@-].*")) {
            s = "'" + s;
        }
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }
}
