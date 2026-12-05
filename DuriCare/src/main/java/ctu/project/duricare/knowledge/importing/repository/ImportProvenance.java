package ctu.project.duricare.knowledge.importing.repository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import ctu.project.duricare.knowledge.governance.dto.GovernanceDtos;
import ctu.project.duricare.knowledge.governance.service.ImportGovernanceAccess;
import ctu.project.duricare.knowledge.importing.exception.ImportFailure;
import ctu.project.duricare.knowledge.importing.service.ImportChunking;
import ctu.project.duricare.knowledge.importing.service.ImportDraftHook;
import ctu.project.duricare.knowledge.importing.service.ImportJson;
import ctu.project.duricare.knowledge.importing.service.ImportPolicy;

import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.Binding;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.ChunkLineage;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.ConfirmRequest;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.Counters;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.Document;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.Extraction;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.FileInfo;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.ProvenanceView;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.Segment;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.Snapshot;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.Span;

/** Immutable, private snapshots. Existing publication/evidence DTOs remain separate. */
public final class ImportProvenance implements ImportDraftHook {
    public record Lineage(UUID chunkId, String contentSha256, String originalExcerptSha256, String locator,
            String locatorStatus, List<Span> selectedSpans) {
    }
    public record Lines(List<Lineage> values) {
    }
    public record Pending(ImportStore.Session session, ConfirmRequest request, UUID documentId, UUID snapshotId) {
    }
    private final ThreadLocal<Pending> pending = new ThreadLocal<>();
    private final ImportStore store;
    private final ImportGovernanceAccess access;
    public ImportProvenance(ImportStore store, ImportGovernanceAccess access) {
        this.store = store;
        this.access = access;
    }
    public AutoCloseable confirming(Pending value) {
        if (pending.get() != null) {
            throw new IllegalStateException("Nested import confirmation");
        }
        pending.set(value);
        return pending::remove;
    }
    @Override
    public Map<String, Object> saved(GovernanceDtos.RevisionResponse revision, long sequence, long actor) {
        Pending initial = pending.get();
        Document doc;
        UUID snapshotId = initial == null ? UUID.randomUUID() : initial.snapshotId();
        List<Lineage> lineage = new ArrayList<>();
        Long omitted;
        if (initial != null) {
            if (initial.session().owner() != actor) {
                throw new ImportFailure(500, "internal_error");
            }
            var p = initial.session().dto();
            var e = p.extraction();
            var f = p.file();
            store.jdbc.update("INSERT INTO " + store.table("document")
                    + "(id,import_id,source_id,owner_user_id,file_info,original_file_sha256,parser,parser_version,normalization,extracted_text,extracted_text_sha256,segments,warnings,counters) VALUES (?,?,?,?,?::jsonb,?,?,?,?,?,?,?::jsonb,?::jsonb,?::jsonb)",
                    initial.documentId(), p.id(), revision.sourceId(), actor, ImportJson.encode(f), f.sha256(),
                    e.parser(), e.parserVersion(), e.normalization(), e.text(), e.textSha256(),
                    ImportJson.encode(e.segments()), ImportJson.encode(e.warnings()), ImportJson.encode(e.counters()));
            doc = document(revision.sourceId());
            var bindings = new HashMap<UUID, Binding>();
            for (var b : initial.request().bindings()) {
                bindings.put(b.clientChunkKey(), b);
            }
            for (int i = 0; i < revision.chunks().size(); i++) {
                var chunk = revision.chunks().get(i);
                var binding = bindings.get(initial.request().chunks().get(i).clientChunkKey());
                ImportChunking.validateSpans(e, binding.selectedSpans());
                String status = binding.locatorStatus();
                if ("EXACT_SPAN".equals(status)) {
                    String text = ImportChunking.content(e, binding.selectedSpans());
                    if (binding.selectedSpans().isEmpty() || !text.equals(chunk.content())
                            || !text.equals(chunk.originalExcerpt())
                            || !ImportChunking.locator(e, binding.selectedSpans()).equals(chunk.locator())) {
                        throw new ImportFailure(400, "invalid_binding");
                    }
                } else if ("USER_VERIFIED".equals(status)) {
                    if (chunk.locator() == null || chunk.locator().isBlank()) {
                        throw new ImportFailure(400, "invalid_binding");
                    }
                } else if (!"UNVERIFIED".equals(status)) {
                    throw new ImportFailure(400, "invalid_binding");
                }
                lineage.add(line(chunk, status, binding.selectedSpans()));
            }
            omitted = ImportChunking.omitted(e, lineage.stream().map(Lineage::selectedSpans).toList());
        } else {
            doc = document(revision.sourceId());
            if (doc == null) {
                return Map.of();
            }
            UUID previousId = sequence == 0 ? revision.baseRevisionId() : revision.id();
            Snapshot previous = previousId == null ? null : latest(previousId);
            boolean proven = previous != null && (sequence == 0 || previous.draftSaveSequence() == sequence - 1);
            if (sequence == 0 && previous != null) {
                var base = access.revision(previousId);
                proven = matches(previous, base);
            }
            Map<UUID, Lineage> old = new HashMap<>();
            if (proven) {
                for (var l : internal(previous.id())) {
                    old.put(l.chunkId(), l);
                }
            }
            for (var c : revision.chunks()) {
                Lineage l = old.get(c.chunkId());
                if (l != null && l.contentSha256().equals(ImportPolicy.sha(c.content()))
                        && l.originalExcerptSha256().equals(ImportPolicy.sha(c.originalExcerpt()))
                        && Objects.equals(l.locator(), c.locator())) {
                    lineage.add(l);
                } else {
                    lineage.add(line(c, "UNVERIFIED", List.of()));
                }
            }
            omitted = ImportChunking.omitted(doc.extraction(), lineage.stream().map(Lineage::selectedSpans).toList());
        }
        String metadata = ImportJson.metadataDigest(revision.metadata()),
                chunks = ImportJson.chunksDigest(revision.chunks());
        store.jdbc.update("INSERT INTO " + store.table("revision_snapshot")
                + "(id,document_id,source_id,revision_id,draft_save_sequence,actor_user_id,metadata_sha256,chunks_sha256,omitted_utf16_units,chunk_lineage) VALUES (?,?,?,?,?,?,?,?,?,?::jsonb)",
                snapshotId, doc.id(), revision.sourceId(), revision.id(), sequence, actor, metadata, chunks, omitted,
                ImportJson.encode(lineage));
        return Map.of("importId", doc.importId().toString(), "documentId", doc.id().toString(), "snapshotId",
                snapshotId.toString(), "metadataSha256", metadata, "chunksSha256", chunks, "chunkCount", lineage.size(),
                "omittedUtf16Units", omitted);
    }
    private static Lineage line(GovernanceDtos.ChunkResponse c, String status, List<Span> spans) {
        return new Lineage(c.chunkId(), ImportPolicy.sha(c.content()), ImportPolicy.sha(c.originalExcerpt()),
                c.locator(), status, List.copyOf(spans));
    }
    private List<Lineage> internal(UUID snapshot) {
        String value = store.jdbc.queryForObject("SELECT jsonb_build_object('values',chunk_lineage)::text FROM "
                + store.table("revision_snapshot") + " WHERE id=?", String.class, snapshot);
        return ImportStore.decode(value, Lines.class).values();
    }
    public Document document(UUID source) {
        var docs = store.jdbc.query("SELECT * FROM " + store.table("document") + " WHERE source_id=?",
                (r, n) -> new Document(r.getObject("id", UUID.class), r.getObject("import_id", UUID.class), source,
                        r.getTimestamp("created_at").toInstant(),
                        ImportStore.decode(r.getString("file_info"), FileInfo.class),
                        new Extraction(r.getString("parser"), r.getString("parser_version"),
                                r.getString("normalization"), r.getString("extracted_text"),
                                r.getString("extracted_text_sha256"),
                                ImportJson.JSON.readerForListOf(Segment.class).readValue(r.getString("segments")),
                                ImportJson.JSON.readerForListOf(String.class).readValue(r.getString("warnings")),
                                ImportStore.decode(r.getString("counters"), Counters.class), false)),
                source);
        return docs.isEmpty() ? null : docs.get(0);
    }
    public Snapshot latest(UUID revision) {
        var found = store.jdbc.query(
                "SELECT * FROM " + store.table("revision_snapshot")
                        + " WHERE revision_id=? ORDER BY draft_save_sequence DESC LIMIT 1",
                (r, n) -> new Snapshot(r.getObject("id", UUID.class), revision, r.getLong("draft_save_sequence"),
                        r.getString("metadata_sha256"), r.getString("chunks_sha256"),
                        r.getTimestamp("saved_at").toInstant(), r.getLong("actor_user_id"),
                        r.getObject("omitted_utf16_units") == null ? null : r.getLong("omitted_utf16_units"),
                        List.of()),
                revision);
        if (found.isEmpty()) {
            return null;
        }
        var s = found.get(0);
        return new Snapshot(s.id(), s.revisionId(), s.draftSaveSequence(), s.metadataSha256(), s.chunksSha256(),
                s.savedAt(), s.actorUserId(), s.omittedUtf16Units(),
                internal(s.id()).stream().map(l -> new ChunkLineage(l.chunkId(), l.contentSha256(), l.locator(),
                        l.locatorStatus(), l.selectedSpans())).toList());
    }
    private boolean matches(Snapshot s, ImportGovernanceAccess.Revision r) {
        return s != null && s.draftSaveSequence() == r.saveSequence()
                && s.metadataSha256().equals(ImportJson.metadataDigest(r.value().metadata()))
                && s.chunksSha256().equals(ImportJson.chunksDigest(r.value().chunks()));
    }
    public ProvenanceView view(UUID id) {
        var r = access.revision(id);
        var d = document(r.value().sourceId());
        if (d == null) {
            return new ProvenanceView("MANUAL", "NOT_APPLICABLE", id, null, null);
        }
        var s = latest(id);
        return new ProvenanceView("IMPORTED", matches(s, r) ? "CURRENT" : "STALE_SNAPSHOT", id, d, s);
    }
}
