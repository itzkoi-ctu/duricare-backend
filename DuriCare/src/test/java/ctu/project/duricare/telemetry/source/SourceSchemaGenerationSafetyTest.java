package ctu.project.duricare.telemetry.source;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import ctu.project.duricare.telemetry.source.config.SourceSchemaGenerationSafety;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SourceSchemaGenerationSafetyTest {
    final SourceSchemaGenerationSafety safety = new SourceSchemaGenerationSafety();

    @Test
    void missingActionDefaultsToValidationAndReadOnlyActionsAreAllowed() {
        var properties = new HashMap<String, Object>();
        safety.customize(properties);
        assertThat(properties.get("hibernate.hbm2ddl.auto")).isEqualTo("validate");
        for (String value : List.of("validate", "none")) {
            safety.customize(new HashMap<>(Map.of("hibernate.hbm2ddl.auto", value)));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"update", "create", "create-drop", "create-only", "drop", "truncate", ""})
    void unsafeHibernateActionsFailBeforeFactoryCreation(String value) {
        assertThatThrownBy(() -> safety.customize(new HashMap<>(Map.of("hibernate.hbm2ddl.auto", value))))
                .hasMessageContaining("SOURCE_AUTOMATIC_DDL_FORBIDDEN");
    }

    @ParameterizedTest
    @ValueSource(strings = {"jakarta.persistence.schema-generation.database.action",
            "javax.persistence.schema-generation.database.action",
            "jakarta.persistence.schema-generation.scripts.action",
            "javax.persistence.schema-generation.scripts.action"})
    void alternateJpaGenerationCannotBypassHibernatePolicy(String key) {
        assertThatThrownBy(
                () -> safety.customize(new HashMap<>(Map.of("hibernate.hbm2ddl.auto", "validate", key, "create"))))
                .hasMessageContaining("SOURCE_AUTOMATIC_DDL_FORBIDDEN");
    }
}
