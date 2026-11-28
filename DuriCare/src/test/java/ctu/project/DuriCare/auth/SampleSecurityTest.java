package ctu.project.DuriCare.auth;
import ctu.project.DuriCare.device.iotlab.sample.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.test.web.servlet.*;
import java.util.*;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.mockito.Mockito.*;
@SpringJUnitConfig(SampleSecurityTest.Config.class) @WebAppConfiguration
@TestPropertySource(properties={"jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=","cors.allowed-origins=http://localhost:5199","auth.csrf-cookie-secure=false"})
class SampleSecurityTest {
 @Configuration @EnableWebSecurity @EnableWebMvc
 @Import({SecurityConfig.class,JwtService.class,SampleController.class,SampleAdvice.class,AuthorizationExceptionHandler.class})
 static class Config {
  @Bean UserRepository users(){return mock(UserRepository.class);}
  @Bean ISampleService service(){return mock(ISampleService.class);}
 }
 @Autowired WebApplicationContext context;@Autowired JwtService jwt;@Autowired UserRepository users;@Autowired ISampleService service;
 MockMvc mvc;User admin,owner,expert;
 static final String ROOT="/api/v2/admin/iotlab/sample-operations",ID="00000000-0000-4000-8000-000000000001";
 @BeforeEach void setup(){reset(users,service);admin=FarmVisualSecurityTest.user("admin@test.invalid",Role.ADMIN);owner=FarmVisualSecurityTest.user("owner@test.invalid",Role.OWNER);expert=FarmVisualSecurityTest.user("expert@test.invalid",Role.EXPERT);for(var u:List.of(admin,owner,expert))when(users.findByEmail(u.getEmail())).thenReturn(Optional.of(u));mvc=webAppContextSetup(context).apply(springSecurity()).build();}
 @Test void anonymous401BeforeBody()throws Exception{mvc.perform(get(ROOT+"/"+ID)).andExpect(status().isUnauthorized());mvc.perform(post(ROOT).content("{")).andExpect(status().isUnauthorized());verifyNoInteractions(service);}
 @Test void nonAdmins403BeforeService()throws Exception{for(var u:List.of(owner,expert)){String token=jwt.generateAccessToken(u);mvc.perform(get(ROOT+"/"+ID).header("Authorization","Bearer "+token)).andExpect(status().isForbidden());mvc.perform(post(ROOT).header("Authorization","Bearer "+token).content("{")).andExpect(status().isForbidden());}verifyNoInteractions(service);}
 @Test void disabledAdmin401BeforeService()throws Exception{String token=jwt.generateAccessToken(admin);admin.setEnabled(false);mvc.perform(get(ROOT+"/"+ID).header("Authorization","Bearer "+token)).andExpect(status().isUnauthorized());verifyNoInteractions(service);}
 @Test void strictBodyAndNoQueryAndNoStoreErrors()throws Exception{String token=jwt.generateAccessToken(admin);mvc.perform(post(ROOT).header("Authorization","Bearer "+token).contentType("application/json").content("{")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ITS_REQUEST_INVALID")).andExpect(header().string("Cache-Control","no-store"));mvc.perform(get(ROOT+"/"+ID+"?force=true").header("Authorization","Bearer "+token)).andExpect(status().isBadRequest());mvc.perform(post(ROOT).header("Authorization","Bearer "+token).contentType("application/x-www-form-urlencoded").content("secret="+"x".repeat(5000))).andExpect(status().isBadRequest());verify(service,times(3)).authorize();verifyNoMoreInteractions(service);}
 @Test void receiptIsActorServiceAndSafeFailure()throws Exception{when(service.read(any())).thenThrow(new SampleFailure(404,"ITS_OPERATION_NOT_FOUND"));mvc.perform(get(ROOT+"/"+ID).header("Authorization","Bearer "+jwt.generateAccessToken(admin))).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("ITS_OPERATION_NOT_FOUND"));}
}
