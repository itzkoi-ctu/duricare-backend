package ctu.project.duricare.knowledge.governance;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.jdbc.core.JdbcTemplate;

import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.knowledge.governance.dto.OriginDeclaration;
import ctu.project.duricare.knowledge.governance.entity.KnowledgeReviewDecision;
import ctu.project.duricare.knowledge.governance.entity.KnowledgeSourceRevision;
import ctu.project.duricare.knowledge.governance.entity.RevisionStatus;
import ctu.project.duricare.knowledge.governance.exception.GovernanceException;
import ctu.project.duricare.knowledge.governance.service.OriginService;
import ctu.project.duricare.knowledge.publication.service.PublicationCanonical;
import ctu.project.duricare.knowledge.publication.service.PublicationCodecTestAccess;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OriginReviewDecisionTest {
    final OriginDeclaration declaration = new OriginDeclaration(OriginDeclaration.OriginClass.EXPERT_AUTHORED,
            OriginDeclaration.AuthorState.NAMED, "TEST author", true, true, "TEST evidence", "TEST permission", 77L);
    class Rows extends JdbcTemplate {
        boolean bound = true;
        int eligibilityQueries;
        @Override
        public <T> T queryForObject(String sql, Class<T> type, Object... args) {
            if (type == Integer.class) {
                return type.cast(4);
            }
            if (type == String.class) {
                return type.cast("a".repeat(64));
            }
            if (sql.contains("app_user")) {
                eligibilityQueries++;
                return type.cast(false);
            }
            if (type == Boolean.class) {
                return type.cast(bound);
            }
            throw new AssertionError("Unexpected query");
        }
        @Override
        public List<Map<String, Object>> queryForList(String sql, Object... args) {
            return List.of(Map.of("declaration", PublicationCodecTestAccess.JSON.writeValueAsString(declaration)));
        }
        @Override
        public int update(String sql, Object... args) {
            throw new AssertionError("Negative or invalid decision must not write positive origin companion");
        }
    }
    KnowledgeReviewDecision decision(RevisionStatus outcome, Long reviewer) {
        var value = new KnowledgeReviewDecision();
        value.setReviewerUserId(reviewer);
        value.setOutcome(outcome);
        return value;
    }
    @ParameterizedTest
    @EnumSource(value = RevisionStatus.class, names = {"REJECTED", "CHANGES_REQUESTED"})
    void negativeDecisionsDoNotRecheckSuspendedAuthorButStillRequireBinding(RevisionStatus outcome) {
        var rows = new Rows();
        var service = new OriginService(rows, "public");
        var revision = new KnowledgeSourceRevision();
        service.review(revision, decision(outcome, 88L), null);
        assertThat(rows.eligibilityQueries).isZero();
        rows.bound = false;
        assertThatThrownBy(() -> service.review(revision, decision(outcome, 88L), null))
                .isInstanceOfSatisfying(GovernanceException.class, error -> {
                    assertThat(error.getStatus()).isEqualTo(409);
                    assertThat(error.getCode()).isEqualTo("origin_changed");
                });
    }
    @ParameterizedTest
    @EnumSource(value = RevisionStatus.class, names = {"APPROVED", "REJECTED", "CHANGES_REQUESTED"})
    void originalAuthorStillCannotReviewAnyOutcome(RevisionStatus outcome) {
        var rows = new Rows();
        var service = new OriginService(rows, "public");
        assertThatThrownBy(() -> service.review(new KnowledgeSourceRevision(), decision(outcome, 77L), null))
                .isInstanceOf(ForbiddenException.class);
        assertThat(rows.eligibilityQueries).isZero();
    }
}
