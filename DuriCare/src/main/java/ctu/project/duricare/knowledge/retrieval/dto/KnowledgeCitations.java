package ctu.project.duricare.knowledge.retrieval.dto;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import ctu.project.duricare.knowledge.importing.service.ImportJson;

/** Allowlisted UI projection. No prose parsing and no claim-level support inference. */
public final class KnowledgeCitations {
    private KnowledgeCitations() {
    }
    public record Chunk(UUID chunkId, String locator, String contentHash, String detailPath) {
    }
    public record Group(UUID citationId, UUID sourceId, UUID revisionId, int revisionNumber, UUID publicationId,
            String sourceTitle, String tier, Integer year, String sourceUrl, String originClass, String authorState,
            String publicAuthorName, String originStatus, List<Chunk> chunks) {
    }
    public record Envelope(int schemaVersion, String status, String supportLevel, List<Group> groups,
            List<Object> claimLinks) {
    }
    public static Envelope none() {
        return new Envelope(1, "NONE", "RETRIEVED_CONTEXT", List.of(), List.of());
    }

    public static UUID citationId(KnowledgeProvenance ref) {
        return UUID.nameUUIDFromBytes(
                ("DURI-CITE-1:" + ref.sourceId() + ":" + ref.revisionId() + ":" + ref.publicationId())
                        .getBytes(StandardCharsets.UTF_8));
    }

    public static Envelope project(List<KnowledgeCitationSnapshot> snapshots, UUID conversation, Long message) {
        if (snapshots.isEmpty()) {
            return none();
        }
        if (snapshots.size() > 64 || conversation == null || message == null) {
            throw new GovernedEvidence.Rejected();
        }
        var grouped = new LinkedHashMap<UUID, List<KnowledgeCitationSnapshot>>();
        for (var snapshot : snapshots) {
            grouped.computeIfAbsent(citationId(snapshot.reference()), ignored -> new ArrayList<>()).add(snapshot);
        }
        var groups = new ArrayList<Group>();
        for (var entry : grouped.entrySet()) {
            var first = entry.getValue().get(0);
            var ref = first.reference();
            var chunks = new LinkedHashMap<UUID, Chunk>();
            for (var value : entry.getValue()) {
                var p = value.reference();
                if (!Objects.equals(first.sourceTitle(), value.sourceTitle())
                        || !Objects.equals(first.originHash(), value.originHash())
                        || !first.originStatus().equals(value.originStatus()) || !first.tier().equals(value.tier())
                        || !Objects.equals(first.sourceUrl(), value.sourceUrl())
                        || !Objects.equals(first.year(), value.year())) {
                    throw new GovernedEvidence.Rejected();
                }
                var chunk = new Chunk(p.chunkId(), p.locator(), p.contentHash(),
                        "/api/agent/conversations/" + conversation + "/messages/" + message + "/citations/"
                                + entry.getKey() + "/chunks/" + p.chunkId());
                var previous = chunks.putIfAbsent(p.chunkId(), chunk);
                if (previous != null && !previous.equals(chunk)) {
                    throw new GovernedEvidence.Rejected();
                }
            }
            groups.add(new Group(entry.getKey(), ref.sourceId(), ref.revisionId(), ref.revisionNumber(),
                    ref.publicationId(), first.sourceTitle(), first.tier(), first.year(), first.sourceUrl(),
                    first.originClass(), first.authorState(), first.publicAuthorName(), first.originStatus(),
                    List.copyOf(chunks.values())));
        }
        boolean reviewed = snapshots.stream().anyMatch(s -> s.originStatus().equals("REVIEWED"));
        var result = new Envelope(1, reviewed ? "VERIFIED_CONTEXT" : "LEGACY_REFERENCE", "RETRIEVED_CONTEXT",
                List.copyOf(groups), List.of());
        if (ImportJson.bytes(result).length > 262144) {
            throw new GovernedEvidence.Rejected();
        }
        return result;
    }
}
