package ctu.project.DuriCare.auth;
import ctu.project.DuriCare.device.farmvisual.*;
import ctu.project.DuriCare.device.source.*;
import ctu.project.DuriCare.device.entity.Farm;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.test.web.servlet.*;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.mockito.Mockito.*;
import java.util.*;

@SpringJUnitConfig(FarmVisualSecurityTest.Config.class) @WebAppConfiguration
@TestPropertySource(properties={"jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=","cors.allowed-origins=http://localhost:5199","auth.csrf-cookie-secure=false"})
class FarmVisualSecurityTest {
 @Configuration @EnableWebSecurity @EnableWebMvc
 @Import({SecurityConfig.class,JwtService.class,FarmVisualController.class,FarmVisualHttpAdvice.class,SourceHttpAdvice.class,AuthorizationExceptionHandler.class})
 static class Config{
  @Bean UserRepository users(){return mock(UserRepository.class);}
  @Bean CurrentUserContext context(){return new CurrentUserContext(mock(ctu.project.DuriCare.device.repository.ZoneRepository.class));}
  @Bean IFarmVisualLayoutService service(CurrentUserContext users){var s=mock(IFarmVisualLayoutService.class);doAnswer(i->{users.assertFarmAccess(i.getArgument(0));return null;}).when(s).authorizeRead(anyLong());return s;}
  @Bean SourceDiscoveryController discovery(CurrentUserContext users){var schema=mock(SourceSchemaCheck.class);when(schema.schema()).thenReturn("public");return new SourceDiscoveryController(new SourceDiscoveryService(new SourceDiscoveryRepository(mock(org.springframework.jdbc.core.JdbcTemplate.class)),users,new FarmVisualSettings(true),new SourceIdentityProperties(true,false),schema,new ctu.project.DuriCare.device.mqtt.MqttRoutingValidator("orchard/+/metrics")));}
 }
 @Autowired WebApplicationContext context;@Autowired JwtService jwt;@Autowired UserRepository users;MockMvc mvc;User admin,owner,expert;
 static final String[] PATHS={"/api/v2/farms/1/layout","/api/v2/farms/1/layout/operations/cc16eb38-cb12-42a5-a145-71bd6cc49031","/api/v2/admin/source-providers","/api/v2/admin/source-streams","/api/v2/admin/source-streams/1","/api/v2/admin/source-routing-contract"};
 static User user(String email,Role role){var u=new User();u.setEmail(email);u.setRole(role);u.setId(11L);if(role==Role.OWNER)u.setFarm(Farm.builder().id(1L).build());return u;}
 @BeforeEach void start(){reset(users);admin=user("admin@test.invalid",Role.ADMIN);owner=user("owner@test.invalid",Role.OWNER);expert=user("expert@test.invalid",Role.EXPERT);for(var u:List.of(admin,owner,expert))when(users.findByEmail(u.getEmail())).thenReturn(Optional.of(u));mvc=webAppContextSetup(context).apply(springSecurity()).build();}
 @Test void anonymousAllNewRoutes401()throws Exception{for(String p:PATHS)mvc.perform(get(p)).andExpect(status().isUnauthorized());mvc.perform(put(PATHS[0]).contentType("application/json").content("{" )).andExpect(status().isUnauthorized());}
 @Test void expertAllNewRoutes403BeforeParsing()throws Exception{String token=jwt.generateAccessToken(expert);for(String p:PATHS)mvc.perform(get(p).header("Authorization","Bearer "+token)).andExpect(status().isForbidden());mvc.perform(put(PATHS[0]).header("Authorization","Bearer "+token).contentType("application/json").content("{")).andExpect(status().isForbidden());}
 @Test void ownerAdminReadsAndMutation403()throws Exception{String token=jwt.generateAccessToken(owner);for(int i=1;i<PATHS.length;i++)mvc.perform(get(PATHS[i]).header("Authorization","Bearer "+token)).andExpect(status().isForbidden());mvc.perform(put(PATHS[0]).header("Authorization","Bearer "+token).contentType("application/json").content("{")).andExpect(status().isForbidden());}
 @Test void ownerOwnReadAndForeignDenial()throws Exception{String t=jwt.generateAccessToken(owner);mvc.perform(get(PATHS[0]).header("Authorization","Bearer "+t)).andExpect(status().isOk());mvc.perform(get("/api/v2/farms/2/layout").header("Authorization","Bearer "+t)).andExpect(status().isForbidden());}
 @Test void disabledAdminEveryRoute401()throws Exception{String t=jwt.generateAccessToken(admin);admin.setEnabled(false);for(String p:PATHS)mvc.perform(get(p).header("Authorization","Bearer "+t)).andExpect(status().isUnauthorized());}
 @Test void staleOwnerEpochAllRoutes401AfterUnlock()throws Exception{String t=jwt.generateAccessToken(owner);owner.setOwnerAuthVersion(2);for(String p:PATHS)mvc.perform(get(p).header("Authorization","Bearer "+t)).andExpect(status().isUnauthorized());}
 @Test void actualCustomRoutingContractAndNoStore()throws Exception{mvc.perform(get(PATHS[5]).header("Authorization","Bearer "+jwt.generateAccessToken(admin))).andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("$.namespace").value("orchard")).andExpect(jsonPath("$.messageKind").value("metrics"));}
 @Test void unknownQueryRejected()throws Exception{mvc.perform(get(PATHS[5]+"?unexpected=1").header("Authorization","Bearer "+jwt.generateAccessToken(admin))).andExpect(status().isBadRequest());}
 @Test void foreignRoleDenialPrecedesBadQuery()throws Exception{mvc.perform(get(PATHS[2]+"?limit=-1").header("Authorization","Bearer "+jwt.generateAccessToken(owner))).andExpect(status().isForbidden());}
 @Test void invalidBodyAdminSafe400()throws Exception{mvc.perform(put(PATHS[0]).header("Authorization","Bearer "+jwt.generateAccessToken(admin)).contentType("application/json").content("{")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("FV_REQUEST_INVALID"));}
}
