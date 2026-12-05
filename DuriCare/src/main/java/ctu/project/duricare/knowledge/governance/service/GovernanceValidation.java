package ctu.project.duricare.knowledge.governance.service;

import java.net.URI;
import java.time.Clock;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import ctu.project.duricare.knowledge.governance.entity.RevisionStatus;
import ctu.project.duricare.knowledge.governance.entity.SourceType;
import ctu.project.duricare.knowledge.governance.exception.GovernanceException;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry.Tier;

import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.Chunk;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.ChunkComment;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.CreateRequest;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.DecisionRequest;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.FieldError;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.Metadata;

/**
 * Shared draft/submission/decision validation; never fetches external evidence.
 */
public final class GovernanceValidation {
    private final List<FieldError> errors = new ArrayList<>();

    private String text(String value, String field, int max, boolean required) {
        String normalized = value == null ? null : value.strip();
        if (required && (normalized == null || normalized.isEmpty())) {
            errors.add(new FieldError(field, "required", "Vui lòng nhập trường bắt buộc."));
        }
        if (normalized != null && normalized.length() > max) {
            errors.add(new FieldError(field, "max_length", "Nội dung vượt giới hạn " + max + " ký tự."));
        }
        return normalized;
    }

    private String optional(String value, String field, int max) {
        String normalized = text(value, field, max, false);
        return normalized == null || normalized.isEmpty() ? null : normalized;
    }

    static CreateRequest draft(Metadata input, List<Chunk> chunks, Clock clock) {
        var v = new GovernanceValidation();
        if (input == null || chunks == null) {
            throw new GovernanceException(400, "validation", List
                    .of(new FieldError(input == null ? "metadata" : "chunks", "required", "Thiếu dữ liệu bản nháp.")));
        }
        Tier tier = input.proposedTier() == null ? Tier.UNKNOWN : input.proposedTier();
        String rationale = v.optional(input.proposedTierRationale(), "metadata.proposedTierRationale", 4000);
        if (tier != Tier.UNKNOWN && rationale == null) {
            v.errors.add(
                    new FieldError("metadata.proposedTierRationale", "required", "Vui lòng nêu căn cứ đề xuất tầng."));
        }
        if (input.sourceType() == null) {
            v.errors.add(new FieldError("metadata.sourceType", "required", "Vui lòng chọn loại nguồn."));
        }
        if (input.year() != null && (input.year() < 1000 || input.year() > Year.now(clock).getValue())) {
            v.errors.add(new FieldError("metadata.year", "range", "Năm phải từ 1000 đến năm hiện tại."));
        }
        String url = v.optional(input.sourceUrl(), "metadata.sourceUrl", 2048);
        if (url != null) {
            try {
                URI u = URI.create(url);
                if (!("https".equalsIgnoreCase(u.getScheme()) || "http".equalsIgnoreCase(u.getScheme()))
                        || u.getHost() == null || u.getUserInfo() != null) {
                    throw new IllegalArgumentException();
                }
            } catch (IllegalArgumentException invalid) {
                v.errors.add(new FieldError("metadata.sourceUrl", "url",
                        "Chỉ chấp nhận URL HTTP(S) tuyệt đối, không chứa thông tin đăng nhập."));
            }
        }
        var metadata = new Metadata(v.text(input.title(), "metadata.title", 300, true),
                v.optional(input.authors(), "metadata.authors", 1000),
                v.optional(input.publisher(), "metadata.publisher", 300), input.sourceType(), input.year(),
                v.optional(input.edition(), "metadata.edition", 100), url,
                v.optional(input.evidenceReference(), "metadata.evidenceReference", 2000),
                v.optional(input.provenanceNotes(), "metadata.provenanceNotes", 4000), tier, rationale);
        if (chunks.size() > 20) {
            v.errors.add(new FieldError("chunks", "max_size", "Tối đa 20 đoạn kiến thức."));
        }
        var result = new ArrayList<Chunk>();
        var seen = new HashSet<UUID>();
        for (int i = 0; i < Math.min(chunks.size(), 20); i++) {
            Chunk c = chunks.get(i);
            String p = "chunks[" + i + "].";
            if (c == null) {
                v.errors.add(new FieldError("chunks[" + i + "]", "required", "Đoạn kiến thức không hợp lệ."));
                continue;
            }
            if (c.chunkId() != null && !seen.add(c.chunkId())) {
                v.errors.add(new FieldError(p + "chunkId", "duplicate", "Mã đoạn kiến thức bị trùng."));
            }
            if (c.topic() == null) {
                v.errors.add(new FieldError(p + "topic", "required", "Vui lòng chọn chủ đề."));
            }
            result.add(
                    new Chunk(c.chunkId(), v.text(c.title(), p + "title", 200, true), c.topic(), c.stage(),
                            Objects.requireNonNullElse(v.text(c.content(), p + "content", 8000, false), ""),
                            Objects.requireNonNullElse(v.text(c.originalExcerpt(), p + "originalExcerpt", 12000, false),
                                    ""),
                            Objects.requireNonNullElse(v.text(c.locator(), p + "locator", 500, false), ""),
                            v.optional(c.applicabilityNotes(), p + "applicabilityNotes", 4000),
                            v.optional(c.measurementNotes(), p + "measurementNotes", 4000)));
        }
        if (!v.errors.isEmpty()) {
            throw new GovernanceException(400, "validation", List.copyOf(v.errors));
        }
        return new CreateRequest(metadata, List.copyOf(result));
    }

    public static void submission(Metadata metadata, List<Chunk> chunks, Clock clock) {
        submission(metadata, chunks, clock, false);
    }

    public static void submission(Metadata metadata, List<Chunk> chunks, Clock clock, boolean originValidated) {
        var normalized = draft(metadata, chunks, clock);
        metadata = normalized.metadata();
        chunks = normalized.chunks();
        var v = new GovernanceValidation();
        if (!originValidated && metadata.authors() == null && metadata.publisher() == null) {
            v.errors.add(new FieldError("metadata.authors", "required", "Cần tác giả hoặc đơn vị phát hành."));
        }
        if (metadata.sourceUrl() == null && metadata.evidenceReference() == null) {
            v.errors.add(
                    new FieldError("metadata.evidenceReference", "required", "Cần URL hoặc tham chiếu bằng chứng."));
        }
        if ((metadata.sourceType() == SourceType.FIELD_INTERVIEW || metadata.sourceType() == SourceType.OTHER)
                && metadata.provenanceNotes() == null) {
            v.errors.add(new FieldError("metadata.provenanceNotes", "required", "Cần ghi chú xuất xứ."));
        }
        if (chunks.isEmpty()) {
            v.errors.add(new FieldError("chunks", "required", "Cần ít nhất một đoạn."));
        }
        for (int i = 0; i < chunks.size(); i++) {
            var c = chunks.get(i);
            String prefix = "chunks[" + i + "].";
            v.text(c.content(), prefix + "content", 8000, true);
            v.text(c.originalExcerpt(), prefix + "originalExcerpt", 12000, true);
            v.text(c.locator(), prefix + "locator", 500, true);
        }
        if (!v.errors.isEmpty()) {
            throw new GovernanceException(400, "validation", List.copyOf(v.errors));
        }
    }

    public static String reason(String reason) {
        var v = new GovernanceValidation();
        var text = v.text(reason, "reason", 4000, true);
        if (!v.errors.isEmpty()) {
            throw new GovernanceException(400, "validation", List.copyOf(v.errors));
        }
        return text;
    }

    static DecisionRequest decision(DecisionRequest in, Set<UUID> chunkIds) {
        if (in == null) {
            throw new GovernanceException(400, "validation");
        }
        version(in.assignmentVersion());
        var v = new GovernanceValidation();
        if (in.outcome() == null
                || !Set.of(RevisionStatus.APPROVED, RevisionStatus.CHANGES_REQUESTED, RevisionStatus.REJECTED)
                        .contains(in.outcome())) {
            v.errors.add(new FieldError("outcome", "invalid", "Quyết định không hợp lệ."));
        }
        String reason = v.text(in.reason(), "reason", 4000, true);
        Tier tier = in.assessedTier() == null ? Tier.UNKNOWN : in.assessedTier();
        String rationale = v.optional(in.tierRationale(), "tierRationale", 4000);
        if (tier != Tier.UNKNOWN && rationale == null) {
            v.errors.add(new FieldError("tierRationale", "required", "Cần căn cứ phân tầng."));
        }
        if (in.conflictOfInterestDeclared() == null || in.checkedSource() == null || in.checkedFaithfulness() == null
                || in.checkedApplicability() == null) {
            v.errors.add(new FieldError("checks", "required", "Cần khai báo đầy đủ các xác nhận."));
        }
        if (Boolean.TRUE.equals(in.conflictOfInterestDeclared())) {
            v.errors.add(new FieldError("conflictOfInterestDeclared", "conflict_of_interest",
                    "Vui lòng đề nghị ADMIN đổi reviewer."));
        }
        if (in.outcome() == RevisionStatus.APPROVED && (tier == Tier.UNKNOWN || !Boolean.TRUE.equals(in.checkedSource())
                || !Boolean.TRUE.equals(in.checkedFaithfulness()) || !Boolean.TRUE.equals(in.checkedApplicability()))) {
            v.errors.add(
                    new FieldError("outcome", "approval_requirements", "Cần tầng A–E và đầy đủ xác nhận để duyệt."));
        }
        var comments = in.chunkComments() == null ? List.<ChunkComment>of() : in.chunkComments();
        if (comments.size() > 20) {
            v.errors.add(new FieldError("chunkComments", "max_size", "Tối đa 20 nhận xét."));
        }
        var normalized = new ArrayList<ChunkComment>();
        var seen = new HashSet<UUID>();
        for (var c : comments) {
            if (c == null || c.chunkId() == null || !chunkIds.contains(c.chunkId()) || !seen.add(c.chunkId())) {
                v.errors.add(new FieldError("chunkComments", "invalid_chunk_id",
                        "Nhận xét phải thuộc đúng đoạn và không trùng."));
                continue;
            }
            normalized.add(new ChunkComment(c.chunkId(), v.text(c.comment(), "chunkComments.comment", 4000, true)));
        }
        if (!v.errors.isEmpty()) {
            throw new GovernanceException(400, "validation", List.copyOf(v.errors));
        }
        return new DecisionRequest(in.version(), in.assignmentVersion(), in.outcome(), reason, tier, rationale, false,
                in.checkedSource(), in.checkedFaithfulness(), in.checkedApplicability(), List.copyOf(normalized));
    }

    public static void version(Long version) {
        if (version == null || version < 0) {
            throw new GovernanceException(400, "validation",
                    List.of(new FieldError("version", "required", "Vui lòng gửi phiên bản không âm.")));
        }
    }
}
