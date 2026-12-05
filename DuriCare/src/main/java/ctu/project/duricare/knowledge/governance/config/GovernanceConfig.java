package ctu.project.duricare.knowledge.governance.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class GovernanceConfig {
    @Bean("knowledgeGovernanceClock")
    Clock clock() {
        return Clock.systemUTC();
    }
}
