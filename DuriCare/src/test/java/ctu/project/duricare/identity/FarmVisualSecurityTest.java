package ctu.project.duricare.identity;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.layout.config.FarmVisualSettings;
import ctu.project.duricare.farm.layout.controller.FarmVisualController;
import ctu.project.duricare.farm.layout.controller.FarmVisualHttpAdvice;
import ctu.project.duricare.farm.layout.service.IFarmVisualLayoutService;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.farm.service.FarmZoneScopeLookupAdapter;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.exception.AuthorizationExceptionHandler;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.identity.security.JwtService;
import ctu.project.duricare.identity.security.SecurityConfig;
import ctu.project.duricare.telemetry.mqtt.service.MqttRoutingValidator;
import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.controller.SourceDiscoveryController;
import ctu.project.duricare.telemetry.source.controller.SourceHttpAdvice;
import ctu.project.duricare.telemetry.source.repository.SourceDiscoveryRepository;
import ctu.project.duricare.telemetry.source.repository.SourceSchemaCheck;
import ctu.project.duricare.telemetry.source.service.SourceDiscoveryService;

import static org.mockito.Mockito.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

@SpringJUnitConfig(FarmVisualSecurityTest.Config.class)
@WebAppConfiguration
@TestPropertySource(properties = {"jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "cors.allowed-origins=http://localhost:5199", "auth.csrf-cookie-secure=false"})
class FarmVisualSecurityTest {
    @Configuration
    @EnableWebSecurity
    @EnableWebMvc
    @Import({SecurityConfig.class, JwtService.class, FarmVisualController.class, FarmVisualHttpAdvice.class,
            SourceHttpAdvice.class, AuthorizationExceptionHandler.class})
    static class Config {
        @Bean
        UserRepository users() {
            return mock(UserRepository.class);
        }
        @Bean
        CurrentUserContext context() {
            return new CurrentUserContext(new FarmZoneScopeLookupAdapter(mock(ZoneRepository.class)));
        }
        @Bean
        IFarmVisualLayoutService service(CurrentUserContext users) {
            var s = mock(IFarmVisualLayoutService.class);
            doAnswer(i -> {
                users.assertFarmAccess(i.getArgument(0));
                return null;
            }).when(s).authorizeRead(anyLong());
            return s;
        }
        @Bean
        SourceDiscoveryController discovery(CurrentUserContext users) {
            var schema = mock(SourceSchemaCheck.class);
            when(schema.schema()).thenReturn("public");
            return new SourceDiscoveryController(new SourceDiscoveryService(
                    new SourceDiscoveryRepository(mock(JdbcTemplate.class)), users, new FarmVisualSettings(true),
                    new SourceIdentityProperties(true, false), schema, new MqttRoutingValidator("orchard/+/metrics")));
        }
    }
    @Autowired
    WebApplicationContext context;
    @Autowired
    JwtService jwt;
    @Autowired
    UserRepository users;
    MockMvc mvc;
    User admin, owner, expert;
    static final String[] PATHS = {"/api/v2/farms/1/layout",
            "/api/v2/farms/1/layout/operations/cc16eb38-cb12-42a5-a145-71bd6cc49031", "/api/v2/admin/source-providers",
            "/api/v2/admin/source-streams", "/api/v2/admin/source-streams/1", "/api/v2/admin/source-routing-contract"};
    static User user(String email, Role role) {
        var u = new User();
        u.setEmail(email);
        u.setRole(role);
        u.setId(11L);
        if (role == Role.OWNER) {
            u.setFarm(Farm.builder().id(1L).build());
        }
        return u;
    }
    @BeforeEach
    void start() {
        reset(users);
        admin = user("admin@test.invalid", Role.ADMIN);
        owner = user("owner@test.invalid", Role.OWNER);
        expert = user("expert@test.invalid", Role.EXPERT);
        for (var u : List.of(admin, owner, expert)) {
            when(users.findByEmail(u.getEmail())).thenReturn(Optional.of(u));
        }
        mvc = webAppContextSetup(context).apply(springSecurity()).build();
    }
    @Test
    void anonymousAllNewRoutes401() throws Exception {
        for (String p : PATHS) {
            mvc.perform(get(p)).andExpect(status().isUnauthorized());
        }
        mvc.perform(put(PATHS[0]).contentType("application/json").content("{")).andExpect(status().isUnauthorized());
    }
    @Test
    void expertAllNewRoutes403BeforeParsing() throws Exception {
        String token = jwt.generateAccessToken(expert);
        for (String p : PATHS) {
            mvc.perform(get(p).header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
        }
        mvc.perform(
                put(PATHS[0]).header("Authorization", "Bearer " + token).contentType("application/json").content("{"))
                .andExpect(status().isForbidden());
    }
    @Test
    void ownerAdminReadsAndMutation403() throws Exception {
        String token = jwt.generateAccessToken(owner);
        for (int i = 1; i < PATHS.length; i++) {
            mvc.perform(get(PATHS[i]).header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
        }
        mvc.perform(
                put(PATHS[0]).header("Authorization", "Bearer " + token).contentType("application/json").content("{"))
                .andExpect(status().isForbidden());
    }
    @Test
    void ownerOwnReadAndForeignDenial() throws Exception {
        String t = jwt.generateAccessToken(owner);
        mvc.perform(get(PATHS[0]).header("Authorization", "Bearer " + t)).andExpect(status().isOk());
        mvc.perform(get("/api/v2/farms/2/layout").header("Authorization", "Bearer " + t))
                .andExpect(status().isForbidden());
    }
    @Test
    void disabledAdminEveryRoute401() throws Exception {
        String t = jwt.generateAccessToken(admin);
        admin.setEnabled(false);
        for (String p : PATHS) {
            mvc.perform(get(p).header("Authorization", "Bearer " + t)).andExpect(status().isUnauthorized());
        }
    }
    @Test
    void staleOwnerEpochAllRoutes401AfterUnlock() throws Exception {
        String t = jwt.generateAccessToken(owner);
        owner.setOwnerAuthVersion(2);
        for (String p : PATHS) {
            mvc.perform(get(p).header("Authorization", "Bearer " + t)).andExpect(status().isUnauthorized());
        }
    }
    @Test
    void actualCustomRoutingContractAndNoStore() throws Exception {
        mvc.perform(get(PATHS[5]).header("Authorization", "Bearer " + jwt.generateAccessToken(admin)))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.namespace").value("orchard"))
                .andExpect(jsonPath("$.messageKind").value("metrics"));
    }
    @Test
    void unknownQueryRejected() throws Exception {
        mvc.perform(get(PATHS[5] + "?unexpected=1").header("Authorization", "Bearer " + jwt.generateAccessToken(admin)))
                .andExpect(status().isBadRequest());
    }
    @Test
    void foreignRoleDenialPrecedesBadQuery() throws Exception {
        mvc.perform(get(PATHS[2] + "?limit=-1").header("Authorization", "Bearer " + jwt.generateAccessToken(owner)))
                .andExpect(status().isForbidden());
    }
    @Test
    void invalidBodyAdminSafe400() throws Exception {
        mvc.perform(put(PATHS[0]).header("Authorization", "Bearer " + jwt.generateAccessToken(admin))
                .contentType("application/json").content("{")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("FV_REQUEST_INVALID"));
    }
}
