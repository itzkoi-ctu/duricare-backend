package ctu.project.duricare.knowledge.governance;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import ctu.project.duricare.knowledge.governance.dto.GovernanceDtos;
import ctu.project.duricare.knowledge.governance.dto.OriginDeclaration;
import ctu.project.duricare.knowledge.governance.exception.GovernanceException;
import ctu.project.duricare.knowledge.publication.service.PublicationCanonical;
import ctu.project.duricare.knowledge.publication.service.PublicationCodecTestAccess;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OriginDeclarationTest {
    private OriginDeclaration parse(String value) {
        return OriginDeclaration.parse(PublicationCodecTestAccess.JSON.readTree(value));
    }

    @Test
    void unknownAuthorHasKnownClassAndNoInventedName() {
        var value = parse("""
                {"originClass":"EXTERNAL_REFERENCE","authorState":"UNKNOWN","declarationConfirmed":true,
                 "displayAuthorized":false,"authorshipEvidence":"TEST documented external origin"}
                """);
        value.requireSubmission();
        assertThat(value.publicProjection()).containsEntry("originClass", "EXTERNAL_REFERENCE")
                .containsEntry("publicAuthorName", null);
        assertThat(value.originHash()).hasSize(64);
    }

    @Test
    void publicHashUsesOnlyApprovedProjectionAndNfc() {
        var a = parse(
                """
                {"originClass":"EXPERT_AUTHORED","authorState":"NAMED","publicAuthorName":"  Nguyễn A  ",
                 "displayAuthorized":true,"displayAuthorizationEvidence":"TEST permission","authorshipEvidence":"TEST authorship","declarationConfirmed":true}
                """);
        var b = parse(PublicationCodecTestAccess.JSON.writeValueAsString(a).replace("TEST permission",
                "TEST different private evidence"));
        a.requireSubmission();
        assertThat(a.publicAuthorName()).isEqualTo("Nguyễn A");
        assertThat(a.originHash()).isEqualTo(b.originHash());
        assertThat(a.publicProjection()).containsOnlyKeys("originClass", "authorState", "publicAuthorName");
        assertThat(a.copiedProposal().declarationConfirmed()).isFalse();
        assertThatThrownBy(a.copiedProposal()::requireSubmission).isInstanceOf(GovernanceException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"originClass\":\"EXPERT_AUTHORED\",\"authorState\":\"NAMED\",\"publicAuthorName\":\"TEST\"}",
            "{\"originClass\":\"UNDETERMINED\",\"authorState\":\"UNKNOWN\",\"declarationConfirmed\":true,\"displayAuthorized\":false,\"authorshipEvidence\":\"TEST\"}",
            "{\"originClass\":\"EXTERNAL_REFERENCE\",\"authorState\":\"UNKNOWN\",\"declarationConfirmed\":false,\"displayAuthorized\":false,\"authorshipEvidence\":\"TEST\"}"})
    void incompleteOrUnconfirmedDraftCannotBeSubmitted(String json) {
        var draft = parse(json);
        assertThatThrownBy(draft::requireSubmission).isInstanceOf(GovernanceException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"[]", "{\"reviewerUserId\":1}", "{\"originClass\":\"EXPERT\"}", "{\"publicAuthorName\":42}",
            "{\"displayAuthorized\":\"true\"}", "{\"originalExpertUserId\":1.5}", "{\"originalExpertUserId\":-1}",
            "{\"authorState\":\"UNKNOWN\",\"publicAuthorName\":\"PRIVATE\"}", "{\"publicAuthorName\":\"TEST\\nNAME\"}"})
    void malformedPrivateOrCoercedInputsAreRejected(String json) {
        assertThatThrownBy(() -> parse(json)).isInstanceOf(GovernanceException.class);
    }

    @Test
    void absentOriginAndExplicitNullRemainDistinctForSave() {
        var absent = PublicationCodecTestAccess.JSON.readValue("{\"version\":0,\"metadata\":null,\"chunks\":[]}",
                GovernanceDtos.SaveRequest.class);
        var cleared = PublicationCodecTestAccess.JSON.readValue(
                "{\"version\":0,\"metadata\":null,\"chunks\":[],\"origin\":null}", GovernanceDtos.SaveRequest.class);
        assertThat(absent.origin()).isNull();
        assertThat(cleared.origin()).isNotNull();
        assertThat(cleared.origin().isNull()).isTrue();
    }

    @Test
    void displayBoundsAndInvalidUnicodeAreRejected() {
        assertThatThrownBy(() -> parse("{\"publicAuthorName\":\"" + "x".repeat(301) + "\"}"))
                .isInstanceOf(GovernanceException.class);
        assertThatThrownBy(() -> parse("{\"publicAuthorName\":\"\\ud800\"}")).isInstanceOf(GovernanceException.class);
    }
}
