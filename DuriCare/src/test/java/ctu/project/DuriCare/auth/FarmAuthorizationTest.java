package ctu.project.DuriCare.auth;

import ctu.project.DuriCare.device.controller.*;
import ctu.project.DuriCare.device.service.*;
import ctu.project.DuriCare.device.alert.*;
import ctu.project.DuriCare.device.repository.*;
import ctu.project.DuriCare.device.entity.*;
import ctu.project.DuriCare.device.enums.*;
import ctu.project.DuriCare.agent.controller.KnowledgeIngestController;
import ctu.project.DuriCare.agent.knowledge.KnowledgeIngestService;
import ctu.project.DuriCare.agent.scheduler.AgenticAlertScheduler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.util.*;
import java.time.Instant;

import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringJUnitConfig(FarmAuthorizationTest.Config.class)
@WebAppConfiguration
@TestPropertySource(properties = {"jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "cors.allowed-origins=http://localhost:5173", "auth.csrf-cookie-secure=false"})
class FarmAuthorizationTest {
    @Test
    void readingsEndpointAcceptsEveryNewTypeAndKeepsAnonymousAndForeignFarmDenied() throws Exception {
        for (var type : SensorType.values()) {
            if (!type.isMappingCreated()) continue;
            String ownPath = "/api/zones/OWN/sensors/" + type + "/readings";
            mvc.perform(get(ownPath)).andExpect(status().isUnauthorized());
            mvc.perform(get("/api/zones/OTHER/sensors/" + type + "/readings").header("Authorization", owner))
                    .andExpect(status().isForbidden());
            verify(readings, never()).getReadings("OTHER", type, null, null);
            mvc.perform(get(ownPath).header("Authorization", owner)).andExpect(status().isOk());
            verify(readings).getReadings("OWN", type, null, null);
        }
    }

    @Configuration
    @EnableWebSecurity
    @EnableWebMvc
    @Import({SecurityConfig.class, JwtService.class, CurrentUserContext.class, AuthorizationExceptionHandler.class,
            FarmController.class, ZoneController.class, TreeController.class, CareLogController.class,
            SensorReadingController.class, OverviewController.class, AlertController.class, AlertQueryService.class,
            AlertAdminController.class, KnowledgeIngestController.class,
            ctu.project.DuriCare.agent.controller.KnowledgeAdminController.class})
    static class Config {
        @Bean
        UserRepository users() {
            return mock(UserRepository.class);
        }

        @Bean
        ZoneRepository zones() {
            return mock(ZoneRepository.class);
        }

        @Bean
        TreeRepository trees() {
            return mock(TreeRepository.class);
        }

        @Bean
        CareLogRepository careLogs() {
            return mock(CareLogRepository.class);
        }

        @Bean
        AlertRepository alerts() {
            return mock(AlertRepository.class);
        }

        @Bean
        IFarmService farms() {
            return mock(IFarmService.class);
        }

        @Bean
        IZoneService zoneService() {
            return mock(IZoneService.class);
        }

        @Bean
        ITreeService treeService() {
            return mock(ITreeService.class);
        }

        @Bean
        ICareLogService careService() {
            return mock(ICareLogService.class);
        }

        @Bean
        SensorReadingQueryService readings() {
            return mock(SensorReadingQueryService.class);
        }

        @Bean
        OverviewService overview() {
            return mock(OverviewService.class);
        }

        @Bean
        AlertCleanupService cleanup() {
            return mock(AlertCleanupService.class);
        }

        @Bean
        AgenticAlertScheduler scheduler() {
            return mock(AgenticAlertScheduler.class);
        }

        @Bean
        KnowledgeIngestService knowledge() {
            return mock(KnowledgeIngestService.class);
        }

        @Bean
        ctu.project.DuriCare.agent.knowledge.KnowledgeSearchService knowledgeSearch() {
            return mock(ctu.project.DuriCare.agent.knowledge.KnowledgeSearchService.class);
        }
    }

    @Autowired
    WebApplicationContext context;
    @Autowired
    JwtService jwt;
    @Autowired
    ZoneRepository zones;
    @Autowired
    TreeRepository trees;
    @Autowired
    CareLogRepository careLogs;
    @Autowired
    AlertRepository alerts;
    @Autowired
    SensorReadingQueryService readings;
    @Autowired
    OverviewService overview;
    MockMvc mvc;
    String owner, admin;

    @Test
    void knowledgeExperimentIsAdminOnlyAndUsesTypedFilters() throws Exception {
        var search = context.getBean(ctu.project.DuriCare.agent.knowledge.KnowledgeSearchService.class);
        reset(search);
        mvc.perform(get("/api/admin/knowledge/search?q=q")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/knowledge/search?q=q").header("Authorization", owner)).andExpect(status().isForbidden());
        verifyNoInteractions(search);
        when(search.compare("q", GrowthStage.RA_HOA, ctu.project.DuriCare.agent.knowledge.KnowledgeEntry.Topic.IRRIGATION))
                .thenReturn(new ctu.project.DuriCare.agent.knowledge.KnowledgeSearchService.Comparison(List.of(), List.of()));
        mvc.perform(get("/api/admin/knowledge/search?q=q&stage=RA_HOA&topic=IRRIGATION").header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.weighted").isEmpty()).andExpect(jsonPath("$.similarityOnly").isEmpty());
        verify(search).compare("q", GrowthStage.RA_HOA, ctu.project.DuriCare.agent.knowledge.KnowledgeEntry.Topic.IRRIGATION);
    }

    @BeforeEach
    void setup() {
        reset(zones, trees, careLogs, alerts, readings, overview);
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        User user = JwtServiceTest.admin();
        user.setEmail("owner@test.invalid");
        user.setRole(Role.OWNER);
        user.setFarm(Farm.builder().id(1L).build());
        var accounts = context.getBean(UserRepository.class);
        reset(accounts);
        when(accounts.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(accounts.findByEmail("admin@test.invalid")).thenReturn(Optional.of(JwtServiceTest.admin()));
        owner = "Bearer " + jwt.generateAccessToken(user);
        admin = "Bearer " + jwt.generateAccessToken(JwtServiceTest.admin());
        when(zones.findFarmIdByCode("OWN")).thenReturn(Optional.of(1L));
        when(zones.findFarmIdByCode("OTHER")).thenReturn(Optional.of(2L));
        when(zones.findCodeById(10L)).thenReturn(Optional.of("OWN"));
        when(zones.findCodeById(20L)).thenReturn(Optional.of("OTHER"));
        when(trees.findZoneCodeById(10L)).thenReturn(Optional.of("OWN"));
        when(trees.findZoneCodeById(20L)).thenReturn(Optional.of("OTHER"));
        when(careLogs.findZoneCodeById(20L)).thenReturn(Optional.of("OTHER"));
    }

    @Test
    void sensorRoutesDenyForeignFarmBeforeReadingQueryAndAdminPasses() throws Exception {
        for (String suffix : List.of("", "/TEMPERATURE/latest", "/TEMPERATURE/readings")) {
            mvc.perform(get("/api/zones/OTHER/sensors" + suffix).header("Authorization", owner))
                    .andExpect(status().isForbidden()).andExpect(content().json("{\"error\":\"forbidden\"}"));
        }
        verifyNoInteractions(readings);
        mvc.perform(get("/api/zones/OTHER/sensors/TEMPERATURE/latest").header("Authorization", admin)).andExpect(status().isOk());
        mvc.perform(get("/api/zones/OWN/sensors/TEMPERATURE/latest").header("Authorization", owner)).andExpect(status().isOk());
    }

    @Test
    void ownerOverviewIgnoresProvidedFarmWhileAdminMustChoose() throws Exception {
        mvc.perform(get("/api/overview?farmId=2").header("Authorization", owner)).andExpect(status().isOk());
        mvc.perform(get("/api/overview").header("Authorization", owner)).andExpect(status().isOk());
        verify(overview, times(2)).getOverview(1L, null);
        verify(overview, never()).getOverview(eq(2L), any());
        mvc.perform(get("/api/overview").header("Authorization", admin)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("farmId is required for ADMIN and must be positive"));
        mvc.perform(get("/api/overview?farmId=2").header("Authorization", admin)).andExpect(status().isOk());
        verify(overview).getOverview(2L, null);
    }

    @Test
    void roleGatesAreActiveForEveryAdminOperation() throws Exception {
        for (String path : List.of("/api/farms", "/api/trees"))
            mvc.perform(get(path).header("Authorization", owner)).andExpect(status().isForbidden());
        for (String path : List.of("/api/farms", "/api/zones", "/api/trees", "/api/agent/knowledge/ingest"))
            mvc.perform(post(path).header("Authorization", owner).contentType("application/json").content("{}"))
                    .andExpect(status().isForbidden());
        for (String path : List.of("/api/farms/1", "/api/zones/1", "/api/trees/1")) {
            mvc.perform(put(path).header("Authorization", owner).contentType("application/json").content("{}"))
                    .andExpect(status().isForbidden());
            mvc.perform(delete(path).header("Authorization", owner)).andExpect(status().isForbidden());
        }
        for (String path : List.of("/api/admin/cleanup-alerts", "/api/admin/agentic-alerts/evaluate"))
            mvc.perform(post(path).header("Authorization", owner)).andExpect(status().isForbidden());
        mvc.perform(get("/api/farms").header("Authorization", admin)).andExpect(status().isOk());
        mvc.perform(post("/api/admin/cleanup-alerts").header("Authorization", admin)).andExpect(status().isOk());
    }

    @Test
    void zoneReadsGrowthStageAndEveryCareOperationCheckOwnership() throws Exception {
        mvc.perform(get("/api/zones/20").header("Authorization", owner)).andExpect(status().isForbidden());
        mvc.perform(get("/api/zones/by-code/OTHER").header("Authorization", owner)).andExpect(status().isForbidden());
        mvc.perform(get("/api/zones/by-code/OWN").header("Authorization", owner)).andExpect(status().isOk());
        mvc.perform(patch("/api/trees/10/growth-stage").header("Authorization", owner)
                .contentType("application/json").content("{\"growthStage\":\"RA_HOA\"}")).andExpect(status().isOk());
        mvc.perform(patch("/api/trees/20/growth-stage").header("Authorization", owner)
                .contentType("application/json").content("{\"growthStage\":\"RA_HOA\"}")).andExpect(status().isForbidden());
        mvc.perform(get("/api/care-logs?zoneCode=OTHER").header("Authorization", owner)).andExpect(status().isForbidden());
        mvc.perform(get("/api/care-logs/20").header("Authorization", owner)).andExpect(status().isForbidden());
        mvc.perform(post("/api/care-logs").header("Authorization", owner).contentType("application/json")
                .content("{\"zoneId\":20}")).andExpect(status().isForbidden());
        mvc.perform(put("/api/care-logs/20").header("Authorization", owner).contentType("application/json")
                .content("{\"zoneId\":10}")).andExpect(status().isForbidden());
        mvc.perform(delete("/api/care-logs/20").header("Authorization", owner)).andExpect(status().isForbidden());
    }

    @Test
    void alertListsFilterInRepositoryAndForeignResolveNeverWrites() throws Exception {
        mvc.perform(get("/api/alerts").header("Authorization", owner)).andExpect(status().isOk());
        verify(alerts).findByZone_Farm_IdAndResolvedFalseOrderByCreatedAtDesc(1L);
        verify(alerts, never()).findByResolvedFalseOrderByCreatedAtDesc();
        mvc.perform(get("/api/zones/OTHER/alerts").header("Authorization", owner)).andExpect(status().isForbidden());
        Alert alert = new Alert();
        alert.setId(99L);
        alert.setZone(Zone.builder().code("OTHER").build());
        when(alerts.findById(99L)).thenReturn(Optional.of(alert));
        mvc.perform(patch("/api/alerts/99/resolve").header("Authorization", owner)).andExpect(status().isForbidden());
        verify(alerts, never()).save(any());
    }
}
