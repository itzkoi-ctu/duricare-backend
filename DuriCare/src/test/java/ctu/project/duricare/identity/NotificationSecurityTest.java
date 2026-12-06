package ctu.project.duricare.identity;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.exception.AuthorizationExceptionHandler;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.JwtService;
import ctu.project.duricare.identity.security.SecurityConfig;
import ctu.project.duricare.notification.client.TelegramBotClient;
import ctu.project.duricare.notification.config.NotificationProperties;
import ctu.project.duricare.notification.controller.NotificationController;
import ctu.project.duricare.notification.controller.TelegramWebhookController;
import ctu.project.duricare.notification.dto.NotificationDtos.LinkCreated;
import ctu.project.duricare.notification.exception.NotificationExceptionHandler;
import ctu.project.duricare.notification.repository.NotificationRepository;
import ctu.project.duricare.notification.service.INotificationService;
import ctu.project.duricare.notification.service.NotificationBotService;
import ctu.project.duricare.notification.service.NotificationPolicy;
import ctu.project.duricare.notification.service.NotificationWebhookService;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

@SpringJUnitConfig(NotificationSecurityTest.Config.class)
@WebAppConfiguration
@TestPropertySource(properties = {"jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "cors.allowed-origins=http://localhost:5199", "auth.csrf-cookie-secure=false"})
class NotificationSecurityTest {
    private static final String HOOK = "/api/notifications/telegram/webhook";
    private static final String SECRET = "TEST_ONLY_WEBHOOK_SECRET_1234567890";

    @Configuration
    @EnableWebSecurity
    @EnableWebMvc
    @Import({SecurityConfig.class, JwtService.class, NotificationController.class, TelegramWebhookController.class,
            NotificationExceptionHandler.class, AuthorizationExceptionHandler.class, NotificationWebhookService.class})
    static class Config {
        @Bean
        UserRepository users() {
            return mock(UserRepository.class);
        }
        @Bean
        INotificationService service() {
            return mock(INotificationService.class);
        }
        @Bean
        NotificationBotService bot() {
            return mock(NotificationBotService.class);
        }
        @Bean
        TelegramBotClient client() {
            return mock(TelegramBotClient.class);
        }
        @Bean
        NotificationPolicy policy() {
            return new NotificationPolicy(new NotificationProperties(false, false, "TEST_bot", SECRET),
                    mock(NotificationRepository.class));
        }
    }

    @Autowired
    WebApplicationContext context;
    @Autowired
    JwtService jwt;
    @Autowired
    UserRepository users;
    @Autowired
    INotificationService service;
    @Autowired
    NotificationBotService bot;
    @Autowired
    TelegramBotClient client;
    private MockMvc mvc;
    private User admin;
    private User owner;
    private User expert;

    @BeforeEach
    void prepare() {
        reset(users, service, bot, client);
        admin = FarmVisualSecurityTest.user("admin@test.invalid", Role.ADMIN);
        owner = FarmVisualSecurityTest.user("owner@test.invalid", Role.OWNER);
        expert = FarmVisualSecurityTest.user("expert@test.invalid", Role.EXPERT);
        for (var user : List.of(admin, owner, expert)) {
            when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        }
        mvc = webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void publicAccessIsLimitedToOneSecretCheckedPostRoute() throws Exception {
        mvc.perform(get("/api/notifications/telegram")).andExpect(status().isUnauthorized());
        mvc.perform(get(HOOK)).andExpect(status().isUnauthorized());
        mvc.perform(post(HOOK + "/extra").content("{}")).andExpect(status().isUnauthorized());
        mvc.perform(post(HOOK).contentType("application/json").content("{}")).andExpect(status().isForbidden());
        mvc.perform(post(HOOK).header("Authorization", "Bearer " + jwt.generateAccessToken(admin))
                .contentType("application/json").content("{}")).andExpect(status().isForbidden());
        verifyNoInteractions(bot, client, service);
    }

    @Test
    void correctWebhookSecretWorksWithoutJwtAndDuplicateReplyIsNotSent() throws Exception {
        when(bot.receive(any())).thenReturn(null);
        mvc.perform(post(HOOK).header("X-Telegram-Bot-Api-Secret-Token", SECRET).contentType("application/json")
                .content("{\"update_id\":1}")).andExpect(status().isOk()).andExpect(jsonPath("$.ok").value(true))
                .andExpect(header().string("Cache-Control", "no-store"));
        verifyNoInteractions(client);
    }

    @Test
    void webhookSizeLimitIsCheckedBeforeBotDecode() throws Exception {
        mvc.perform(post(HOOK).header("X-Telegram-Bot-Api-Secret-Token", SECRET).contentType("application/json")
                .content(new byte[65537])).andExpect(status().isPayloadTooLarge());
        verifyNoInteractions(bot, client);
    }

    @Test
    void expertCannotUseSelfServiceAndOwnerCannotSupplyAnAlternateUserId() throws Exception {
        mvc.perform(post("/api/notifications/telegram/link-intents")
                .header("Authorization", "Bearer " + jwt.generateAccessToken(expert)).contentType("application/json")
                .content("{}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/notifications/telegram/link-intents")
                .header("Authorization", "Bearer " + jwt.generateAccessToken(owner)).contentType("application/json")
                .content("{\"userId\":1}")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NF_VALIDATION"));
        verifyNoInteractions(service);
    }

    @Test
    void authenticatedOwnerCanCreateOwnIntentWithNoStoreResponse() throws Exception {
        when(service.createLink()).thenReturn(
                new LinkCreated(UUID.randomUUID(), "0", Instant.now(), "https://t.me/TEST_bot?start=TEST_NOT_VALID"));
        mvc.perform(post("/api/notifications/telegram/link-intents")
                .header("Authorization", "Bearer " + jwt.generateAccessToken(owner)).contentType("application/json")
                .content("{}")).andExpect(status().isCreated()).andExpect(jsonPath("$.version").value("0"))
                .andExpect(header().string("Cache-Control", "no-store"));
    }

    @Test
    void disabledAndStaleSessionsAreDeniedByExistingJwtFilter() throws Exception {
        String token = jwt.generateAccessToken(owner);
        owner.setOwnerAuthVersion(3);
        mvc.perform(get("/api/notifications/telegram").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
        token = jwt.generateAccessToken(admin);
        admin.setEnabled(false);
        mvc.perform(get("/api/notifications/telegram").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    void rejectsNumericVersionsAndNonBooleanChoicesBeforeService() throws Exception {
        mvc.perform(put("/api/notifications/zones/101/subscription")
                .header("Authorization", "Bearer " + jwt.generateAccessToken(owner)).contentType("application/json")
                .content("{\"expectedVersion\":0,\"hardAlerts\":true,\"agenticAlerts\":false}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }
}
