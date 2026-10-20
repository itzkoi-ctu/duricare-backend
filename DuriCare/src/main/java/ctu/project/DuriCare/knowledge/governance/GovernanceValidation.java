package ctu.project.DuriCare.knowledge.governance;

import ctu.project.DuriCare.agent.knowledge.KnowledgeEntry.Tier;
import java.net.URI;
import java.time.Clock;
import java.time.Year;
import java.util.*;
import static ctu.project.DuriCare.knowledge.governance.GovernanceDtos.*;

/** Draft validation only. Submission requirements deliberately belong to Phase 1B-2. */
final class GovernanceValidation {
    private final List<FieldError> errors = new ArrayList<>();
    private String text(String value, String field, int max, boolean required) {
        String normalized = value == null ? null : value.strip();
        if (required && (normalized == null || normalized.isEmpty()))
            errors.add(new FieldError(field, "required", "Vui lòng nhập trường bắt buộc."));
        if (normalized != null && normalized.length() > max)
            errors.add(new FieldError(field, "max_length", "Nội dung vượt giới hạn " + max + " ký tự."));
        return normalized;
    }
    private String optional(String value, String field, int max) {
        String normalized = text(value, field, max, false);
        return normalized == null || normalized.isEmpty() ? null : normalized;
    }
    static CreateRequest draft(Metadata input, List<Chunk> chunks, Clock clock) {
        var v = new GovernanceValidation();
        if (input == null || chunks == null) throw new GovernanceException(400, "validation",
                List.of(new FieldError(input == null ? "metadata" : "chunks", "required", "Thiếu dữ liệu bản nháp.")));
        Tier tier = input.proposedTier() == null ? Tier.UNKNOWN : input.proposedTier();
        String rationale = v.optional(input.proposedTierRationale(), "metadata.proposedTierRationale", 4000);
        if (tier != Tier.UNKNOWN && rationale == null) v.errors.add(new FieldError("metadata.proposedTierRationale", "required", "Vui lòng nêu căn cứ đề xuất tầng."));
        if (input.sourceType() == null) v.errors.add(new FieldError("metadata.sourceType", "required", "Vui lòng chọn loại nguồn."));
        if (input.year() != null && (input.year() < 1000 || input.year() > Year.now(clock).getValue()))
            v.errors.add(new FieldError("metadata.year", "range", "Năm phải từ 1000 đến năm hiện tại."));
        String url = v.optional(input.sourceUrl(), "metadata.sourceUrl", 2048);
        if (url != null) {
            try {
                URI u = URI.create(url);
                if (!("https".equalsIgnoreCase(u.getScheme()) || "http".equalsIgnoreCase(u.getScheme()))
                        || u.getHost() == null || u.getUserInfo() != null) throw new IllegalArgumentException();
            } catch (IllegalArgumentException invalid) {
                v.errors.add(new FieldError("metadata.sourceUrl", "url", "Chỉ chấp nhận URL HTTP(S) tuyệt đối, không chứa thông tin đăng nhập."));
            }
        }
        var metadata = new Metadata(v.text(input.title(), "metadata.title", 300, true),
                v.optional(input.authors(), "metadata.authors", 1000), v.optional(input.publisher(), "metadata.publisher", 300),
                input.sourceType(), input.year(), v.optional(input.edition(), "metadata.edition", 100), url,
                v.optional(input.evidenceReference(), "metadata.evidenceReference", 2000),
                v.optional(input.provenanceNotes(), "metadata.provenanceNotes", 4000), tier, rationale);
        if (chunks.size() > 20) v.errors.add(new FieldError("chunks", "max_size", "Tối đa 20 đoạn kiến thức."));
        var result = new ArrayList<Chunk>();
        var seen = new HashSet<UUID>();
        for (int i = 0; i < Math.min(chunks.size(), 20); i++) {
            Chunk c = chunks.get(i);
            String p = "chunks[" + i + "].";
            if (c == null) { v.errors.add(new FieldError("chunks[" + i + "]", "required", "Đoạn kiến thức không hợp lệ.")); continue; }
            if (c.chunkId() != null && !seen.add(c.chunkId())) v.errors.add(new FieldError(p + "chunkId", "duplicate", "Mã đoạn kiến thức bị trùng."));
            if (c.topic() == null) v.errors.add(new FieldError(p + "topic", "required", "Vui lòng chọn chủ đề."));
            result.add(new Chunk(c.chunkId(), v.text(c.title(), p + "title", 200, true), c.topic(), c.stage(),
                    Objects.requireNonNullElse(v.text(c.content(), p + "content", 8000, false), ""),
                    Objects.requireNonNullElse(v.text(c.originalExcerpt(), p + "originalExcerpt", 12000, false), ""),
                    Objects.requireNonNullElse(v.text(c.locator(), p + "locator", 500, false), ""),
                    v.optional(c.applicabilityNotes(), p + "applicabilityNotes", 4000),
                    v.optional(c.measurementNotes(), p + "measurementNotes", 4000)));
        }
        if (!v.errors.isEmpty()) throw new GovernanceException(400, "validation", List.copyOf(v.errors));
        return new CreateRequest(metadata, List.copyOf(result));
    }
    static void version(Long version) {
        if (version == null || version < 0) throw new GovernanceException(400, "validation",
                List.of(new FieldError("version", "required", "Vui lòng gửi phiên bản không âm.")));
    }
}
