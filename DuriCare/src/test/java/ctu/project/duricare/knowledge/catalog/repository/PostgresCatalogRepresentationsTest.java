package ctu.project.duricare.knowledge.catalog.repository;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.node.ArrayNode;

import ctu.project.duricare.knowledge.publication.service.PublicationCanonical;
import ctu.project.duricare.knowledge.publication.service.PublicationCodecTestAccess;

import static org.assertj.core.api.Assertions.assertThat;

class PostgresCatalogRepresentationsTest {
    @Test
    void onlyWholeReviewedDefinitionsAreAliased() {
        var pairs = PublicationCodecTestAccess.JSON
                .readTree(PublicationCatalogReadiness.resource("db/postgres-catalog-representations.json"));
        var names = pairs.propertyNames().iterator();
        int count = 0;
        while (names.hasNext()) {
            String key = names.next();
            var catalog = PublicationCodecTestAccess.JSON
                    .readTree("{\"constraints\":[[\"table\",\"name\",\"\",true]],\"indexes\":[]}");
            ((ArrayNode) catalog.path("constraints").path(0)).set(2,
                    PublicationCodecTestAccess.JSON.getNodeFactory().stringNode(key));
            var actual = PostgresCatalogRepresentations.publication("__SCHEMA__", catalog);
            assertThat(actual.path("constraints").path(0).path(2).asString()).isEqualTo(pairs.path(key).asString());
            assertThat(catalog.path("constraints").path(0).path(2).asString()).isEqualTo(key);
            count++;
        }
        assertThat(count).isEqualTo(29);
    }

    @Test
    void unknownValuesPredicatesAndSqlLikeFunctionBodiesArePreservedForRejection() {
        String unknown = "CHECK (status::text = ANY (ARRAY['QUEUED'::character varying::text,'UNREVIEWED'::character varying::text]))";
        var catalog = PublicationCodecTestAccess.JSON
                .readTree("{\"constraints\":[[\"t\",\"c\",\"\",false]],\"indexes\":[],\"functions\":[\"untouched\"]}");
        ((ArrayNode) catalog.path("constraints").path(0)).set(2,
                PublicationCodecTestAccess.JSON.getNodeFactory().stringNode(unknown));
        assertThat(PostgresCatalogRepresentations.publication("public", catalog)).isEqualTo(catalog);
    }
}
