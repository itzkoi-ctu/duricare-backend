package ctu.project.duricare.farm.setup.controller;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.mock.env.MockEnvironment;

import ctu.project.duricare.farm.setup.config.FarmSetupStartupSafety;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FarmSetupStartupTest {
    @Test
    void defaultValidateNeverNeedsNoDatasourceOrReceiptSchema() {
        assertThatCode(() -> FarmSetupStartupSafety.farmSetupAutomaticDdlSafety(new MockEnvironment())
                .postProcessBeanFactory(new DefaultListableBeanFactory())).doesNotThrowAnyException();
    }
    @Test
    void automaticSchemaOrSqlActionsRejectedBeforeBeans() {
        for (String property : new String[]{"spring.jpa.hibernate.ddl-auto",
                "spring.jpa.properties.hibernate.hbm2ddl.auto", "spring.sql.init.mode",
                "spring.jpa.properties.jakarta.persistence.schema-generation.database.action",
                "spring.jpa.properties.javax.persistence.schema-generation.scripts.action"}) {
            assertThatThrownBy(() -> FarmSetupStartupSafety
                    .farmSetupAutomaticDdlSafety(new MockEnvironment().withProperty(property,
                            property.endsWith("mode") ? "always" : "create"))
                    .postProcessBeanFactory(new DefaultListableBeanFactory()))
                    .hasMessage("FARM_SETUP_AUTOMATIC_DDL_FORBIDDEN");
        }
    }
}
