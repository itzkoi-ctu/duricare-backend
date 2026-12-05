package ctu.project.duricare.knowledge.catalog.repository;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.node.ArrayNode;

import ctu.project.duricare.knowledge.publication.service.PublicationCanonical;
import ctu.project.duricare.knowledge.publication.service.PublicationCodecTestAccess;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CatalogFunctionBodiesTest {
    @Test
    void publishedSha256VectorAndOnlyExistingCrLfNormalization() {
        assertThat(CatalogFunctionBodies.sha256("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        assertThat(CatalogFunctionBodies.sha256("a\r\nb")).isEqualTo(CatalogFunctionBodies.sha256("a\nb"));
        assertThat(CatalogFunctionBodies.sha256("a\rb")).isNotEqualTo(CatalogFunctionBodies.sha256("a\nb"));
        assertThat(CatalogFunctionBodies.sha256("é")).isNotEqualTo(CatalogFunctionBodies.sha256("e\u0301"));
    }

    @Test
    void projectsExpectedBodiesWithoutMutatingContractResourcesOrOtherMetadata() {
        var original = PublicationCodecTestAccess.JSON.readTree(PublicationCatalogReadiness
                .resource("db/knowledge-publication-worker-catalog.json").replace("__SCHEMA__", "public"));
        var compact = CatalogFunctionBodies.expected(original);
        assertThat(compact.path("columns")).isEqualTo(original.path("columns"));
        for (int i = 0; i < original.path("functions").size(); i++) {
            var before = original.path("functions").path(i);
            var after = compact.path("functions").path(i);
            assertThat(after.path(1).asString()).isEqualTo(CatalogFunctionBodies.sha256(before.path(1).asString()));
            assertThat(before.path(1).asString()).isNotEqualTo(after.path(1).asString());
            for (int field = 0; field < before.size(); field++) {
                if (field != 1) {
                    assertThat(after.path(field)).isEqualTo(before.path(field));
                }
            }
        }
    }

    @Test
    void bodyMutationOrMetadataMutationStillChangesExpectedEvidence() {
        var original = PublicationCodecTestAccess.JSON.readTree(PublicationCatalogReadiness
                .resource("db/knowledge-publication-catalog.json").replace("__SCHEMA__", "public"));
        var body = original.deepCopy();
        var metadata = original.deepCopy();
        var first = (ArrayNode) body.path("functions").path(0);
        first.set(1, PublicationCodecTestAccess.JSON.getNodeFactory()
                .stringNode(first.path(1).asString() + "\n-- TEST changed"));
        ((ArrayNode) metadata.path("functions").path(0)).set(2,
                PublicationCodecTestAccess.JSON.getNodeFactory().booleanNode(true));
        assertThat(CatalogFunctionBodies.expected(body)).isNotEqualTo(CatalogFunctionBodies.expected(original));
        assertThat(CatalogFunctionBodies.expected(metadata)).isNotEqualTo(CatalogFunctionBodies.expected(original));
    }

    @Test
    void sqlProjectionUsesQualifiedBuiltinsAndRequiresOneExactReviewedSlot() {
        String original = PublicationCatalogReadiness.resource("db/publication-catalog-readonly.sql");
        String projected = CatalogFunctionBodies.query(original);
        assertThat(projected).contains("pg_catalog.encode(pg_catalog.sha256(pg_catalog.convert_to(")
                .contains("p.prosecdef,p.provolatile,p.proparallel,p.proisstrict,p.proretset,p.proleakproof");
        assertThatThrownBy(() -> CatalogFunctionBodies.query("SELECT 1")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> CatalogFunctionBodies.query(original + original))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> CatalogFunctionBodies.expected(PublicationCodecTestAccess.JSON.readTree("{}")))
                .isInstanceOf(IllegalStateException.class);
    }
}
