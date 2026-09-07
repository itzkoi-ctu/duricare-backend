package ctu.project.DuriCare.agent.config;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AgentConfig {
    @Bean
    public ChatClient chatClient(ChatClient.Builder chatClientBuilder) {
        return chatClientBuilder
                .defaultSystem("You are DuriCare's garden assistant. "
                        + "Use getSensorData only when the user asks about current or latest "
                        + "temperature, air humidity, or soil moisture for a specific zone. "
                        + "Use getWeather when the user asks about weather, rain forecast, "
                        + "or whether irrigation may be needed for a specific zone. "
                        + "Do not call either tool for unrelated questions or historical data.")
                .build();
    }
}
