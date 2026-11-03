package ctu.project.DuriCare.knowledge.governance;

import org.springframework.context.annotation.*;

import java.time.Clock;

@Configuration
public class GovernanceConfig {
    @Bean("knowledgeGovernanceClock")
    Clock clock() {
        return Clock.systemUTC();
    }
}
