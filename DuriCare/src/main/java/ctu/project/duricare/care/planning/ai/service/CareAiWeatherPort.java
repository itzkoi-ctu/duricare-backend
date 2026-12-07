package ctu.project.duricare.care.planning.ai.service;

import java.time.Instant;

import tools.jackson.databind.JsonNode;

public interface CareAiWeatherPort {
    JsonNode snapshot(long farm, Instant capturedAt);
}
