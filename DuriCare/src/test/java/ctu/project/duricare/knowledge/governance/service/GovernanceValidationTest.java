package ctu.project.duricare.knowledge.governance.service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.knowledge.governance.entity.SourceType;
import ctu.project.duricare.knowledge.governance.exception.GovernanceException;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry.Tier;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry.Topic;

import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.Chunk;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.CreateRequest;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.Metadata;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GovernanceValidationTest {
    private final Clock clock = Clock.fixed(Instant.parse("2026-10-18T00:00:00Z"), ZoneOffset.UTC);

    private Metadata meta(String title, String url, Integer year, Tier tier, String rationale) {
        return new Metadata(title, null, " ", SourceType.OTHER, year, null, url, null, null, tier, rationale);
    }

    @Test
    void draftAllowsMissingSubmissionEvidenceAndNormalizesOptionalWhitespace() {
        var result = GovernanceValidation.draft(meta(" TEST ", null, null, null, null), List.of(), clock);
        assertThat(result.metadata().title()).isEqualTo("TEST");
        assertThat(result.metadata().publisher()).isNull();
        assertThat(result.metadata().proposedTier()).isEqualTo(Tier.UNKNOWN);
        assertThat(result.chunks()).isEmpty();
    }

    @Test
    void currentYearUsesInjectedClockAndDoesNotGuessMissingYear() {
        assertThat(GovernanceValidation.draft(meta("TEST", null, 2026, Tier.UNKNOWN, null), List.of(), clock).metadata()
                .year()).isEqualTo(2026);
        assertThatThrownBy(
                () -> GovernanceValidation.draft(meta("TEST", null, 2027, Tier.UNKNOWN, null), List.of(), clock))
                .isInstanceOf(GovernanceException.class);
        assertThatThrownBy(
                () -> GovernanceValidation.draft(meta("TEST", null, 999, Tier.UNKNOWN, null), List.of(), clock))
                .isInstanceOf(GovernanceException.class);
    }

    @Test
    void rejectsCredentialUrlsNonHttpAndTierWithoutRationale() {
        for (String url : List.of("file:///etc/passwd", "https://user:password@example.invalid/doc", "/relative")) {
            assertThatThrownBy(
                    () -> GovernanceValidation.draft(meta("TEST", url, null, Tier.UNKNOWN, null), List.of(), clock))
                    .isInstanceOf(GovernanceException.class);
        }
        assertThatThrownBy(() -> GovernanceValidation.draft(meta("TEST", null, null, Tier.A, " "), List.of(), clock))
                .isInstanceOf(GovernanceException.class);
    }

    @Test
    void rejectsDuplicateChunkIdsAndPreservesNewlinesAndNumericalText() {
        var c = new Chunk(UUID.randomUUID(), "TEST", Topic.GENERAL, null, " TEST 12.5\nsecond line ", "", "", null,
                null);
        var valid = GovernanceValidation.draft(meta("TEST", null, null, Tier.UNKNOWN, null), List.of(c), clock);
        assertThat(valid.chunks().get(0).content()).isEqualTo("TEST 12.5\nsecond line");
        assertThatThrownBy(() -> GovernanceValidation.draft(valid.metadata(), List.of(c, c), clock))
                .isInstanceOf(GovernanceException.class);
    }

    @Test
    void stageMustBeExplicitAndUnknownFieldsFailAtEveryDtoLevel() {
        var json = JsonMapper.builder().build();
        String chunk = "{\"title\":\"TEST\",\"topic\":\"GENERAL\",\"stage\":null,\"content\":\"\",\"locator\":\"\",\"originalExcerpt\":\"\"}";
        assertThat(json.readValue(chunk, Chunk.class).stage()).isNull();
        assertThatThrownBy(() -> json.readValue(chunk.replace("\"stage\":null,", ""), Chunk.class))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(
                () -> json.readValue("{\"metadata\":null,\"chunks\":[],\"ownerUserId\":1}", CreateRequest.class))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> json.readValue("{\"title\":\"TEST\",\"assessedTier\":\"A\"}", Metadata.class))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> json.readValue(chunk.replace("\"content\":", "\"status\":\"APPROVED\",\"content\":"),
                Chunk.class)).isInstanceOf(RuntimeException.class);
    }

    @Test
    void enforcesUtf16LengthsAndMaximumChunkCount() {
        assertThatThrownBy(
                () -> GovernanceValidation.draft(meta("😀".repeat(151), null, null, null, null), List.of(), clock))
                .isInstanceOf(GovernanceException.class);
        var c = new Chunk(null, "TEST", Topic.GENERAL, null, "", "", "", null, null);
        assertThatThrownBy(() -> GovernanceValidation.draft(meta("TEST", null, null, null, null),
                Collections.nCopies(21, c), clock)).isInstanceOf(GovernanceException.class);
    }
}
