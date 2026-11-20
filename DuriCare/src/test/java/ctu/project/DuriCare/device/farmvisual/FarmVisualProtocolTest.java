package ctu.project.DuriCare.device.farmvisual;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class FarmVisualProtocolTest {
 @Test void approvedGoldenAndHostileProtocolCases()throws Exception{
  var path=java.nio.file.Path.of("src/test/resources/farm-visual-examples.json");
  FarmVisualProtocolChecks.main(new String[]{path.toString()});
 }
 @Test void startupRejectsSqlInitBeforeAnyBeanCreation(){
  var env=new org.springframework.mock.env.MockEnvironment().withProperty("farm-visual.enabled","true").withProperty("spring.sql.init.mode","always");
  assertThatThrownBy(()->FarmVisualStartupSafety.farmVisualAutomaticDdlSafety(env).postProcessBeanFactory(new org.springframework.beans.factory.support.DefaultListableBeanFactory())).hasMessage("FARM_VIS_AUTOMATIC_DDL_FORBIDDEN");
 }
 @Test void startupRejectsHibernateUpdate(){
  var env=new org.springframework.mock.env.MockEnvironment().withProperty("farm-visual.enabled","true").withProperty("spring.jpa.hibernate.ddl-auto","update");
  assertThatThrownBy(()->FarmVisualStartupSafety.farmVisualAutomaticDdlSafety(env).postProcessBeanFactory(new org.springframework.beans.factory.support.DefaultListableBeanFactory())).hasMessage("FARM_VIS_AUTOMATIC_DDL_FORBIDDEN");
 }
 @Test void startupOffNoFeatureLookup(){
  var env=new org.springframework.mock.env.MockEnvironment().withProperty("farm-visual.enabled","false");
  FarmVisualStartupSafety.farmVisualAutomaticDdlSafety(env).postProcessBeanFactory(new org.springframework.beans.factory.support.DefaultListableBeanFactory());
 }
 @Test void disabledFeatureStillCannotAutomaticallyInitializeSql(){
  var env=new org.springframework.mock.env.MockEnvironment().withProperty("farm-visual.enabled","false").withProperty("spring.sql.init.mode","always");
  assertThatThrownBy(()->FarmVisualStartupSafety.farmVisualAutomaticDdlSafety(env).postProcessBeanFactory(new org.springframework.beans.factory.support.DefaultListableBeanFactory())).hasMessage("FARM_VIS_AUTOMATIC_DDL_FORBIDDEN");
 }

}
