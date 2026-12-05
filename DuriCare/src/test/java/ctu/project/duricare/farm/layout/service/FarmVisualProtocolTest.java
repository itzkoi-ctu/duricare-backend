package ctu.project.duricare.farm.layout.service;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.mock.env.MockEnvironment;

import ctu.project.duricare.farm.layout.config.FarmVisualStartupSafety;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FarmVisualProtocolTest {
    @Test
    void approvedGoldenAndHostileProtocolCases() throws Exception {
        var path = Path.of("src/test/resources/farm-visual-examples.json");
        FarmVisualProtocolChecks.main(new String[]{path.toString()});
    }
    @Test
    void startupRejectsSqlInitBeforeAnyBeanCreation() {
        var env = new MockEnvironment().withProperty("farm-visual.enabled", "true").withProperty("spring.sql.init.mode",
                "always");
        assertThatThrownBy(() -> FarmVisualStartupSafety.farmVisualAutomaticDdlSafety(env)
                .postProcessBeanFactory(new DefaultListableBeanFactory()))
                .hasMessage("FARM_VIS_AUTOMATIC_DDL_FORBIDDEN");
    }
    @Test
    void startupRejectsHibernateUpdate() {
        var env = new MockEnvironment().withProperty("farm-visual.enabled", "true")
                .withProperty("spring.jpa.hibernate.ddl-auto", "update");
        assertThatThrownBy(() -> FarmVisualStartupSafety.farmVisualAutomaticDdlSafety(env)
                .postProcessBeanFactory(new DefaultListableBeanFactory()))
                .hasMessage("FARM_VIS_AUTOMATIC_DDL_FORBIDDEN");
    }
    @Test
    void startupOffNoFeatureLookup() {
        var env = new MockEnvironment().withProperty("farm-visual.enabled", "false");
        FarmVisualStartupSafety.farmVisualAutomaticDdlSafety(env)
                .postProcessBeanFactory(new DefaultListableBeanFactory());
    }
    @Test
    void disabledFeatureStillCannotAutomaticallyInitializeSql() {
        var env = new MockEnvironment().withProperty("farm-visual.enabled", "false")
                .withProperty("spring.sql.init.mode", "always");
        assertThatThrownBy(() -> FarmVisualStartupSafety.farmVisualAutomaticDdlSafety(env)
                .postProcessBeanFactory(new DefaultListableBeanFactory()))
                .hasMessage("FARM_VIS_AUTOMATIC_DDL_FORBIDDEN");
    }

}
