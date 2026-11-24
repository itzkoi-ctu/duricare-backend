package ctu.project.DuriCare.device.setup;

import org.junit.jupiter.api.*;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import static org.assertj.core.api.Assertions.*;

class FarmSetupStartupTest {
    @Test void defaultValidateNeverNeedsNoDatasourceOrReceiptSchema() {
        assertThatCode(()->FarmSetupStartupSafety.farmSetupAutomaticDdlSafety(new MockEnvironment()).postProcessBeanFactory(new DefaultListableBeanFactory())).doesNotThrowAnyException();
    }
    @Test void automaticSchemaOrSqlActionsRejectedBeforeBeans() {
        for(String property:new String[]{"spring.jpa.hibernate.ddl-auto","spring.jpa.properties.hibernate.hbm2ddl.auto","spring.sql.init.mode","spring.jpa.properties.jakarta.persistence.schema-generation.database.action","spring.jpa.properties.javax.persistence.schema-generation.scripts.action"})
            assertThatThrownBy(()->FarmSetupStartupSafety.farmSetupAutomaticDdlSafety(new MockEnvironment().withProperty(property,property.endsWith("mode")?"always":"create")).postProcessBeanFactory(new DefaultListableBeanFactory())).hasMessage("FARM_SETUP_AUTOMATIC_DDL_FORBIDDEN");
    }
}
