package ctu.project.DuriCare.agent.controller;

import ctu.project.DuriCare.agent.dto.AgentAskRequest;
import ctu.project.DuriCare.agent.dto.AgentAskResponse;
import ctu.project.DuriCare.agent.tool.AlertTool;
import ctu.project.DuriCare.agent.tool.CareHistoryTool;
import ctu.project.DuriCare.agent.tool.KnowledgeSearchTool;
import ctu.project.DuriCare.agent.tool.SensorDataTool;
import ctu.project.DuriCare.agent.tool.WeatherTool;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/agent")
@RequiredArgsConstructor
@Slf4j
public class AgentTestController {
    private final ChatClient chatClient;
    private final SensorDataTool sensorDataTool;
    private final WeatherTool weatherTool;
    private final KnowledgeSearchTool knowledgeSearchTool;
    private final CareHistoryTool careHistoryTool;
    private final AlertTool alertTool;

    @PostMapping("/ask")
    public AgentAskResponse ask(@RequestBody AgentAskRequest request) {
        String answer = chatClient.prompt()
                .user(request.question())
                .tools(sensorDataTool, weatherTool, knowledgeSearchTool, careHistoryTool, alertTool)
                .call()
                .content();
        return new AgentAskResponse(answer);
    }
}
