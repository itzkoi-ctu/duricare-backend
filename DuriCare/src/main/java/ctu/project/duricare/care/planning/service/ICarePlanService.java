package ctu.project.duricare.care.planning.service;

import java.time.LocalDate;
import java.util.UUID;

import tools.jackson.databind.JsonNode;

import ctu.project.duricare.care.planning.dto.CareCommand;

public interface ICarePlanService {
    JsonNode capabilities(long farm);

    JsonNode context(long farm, long zone);

    JsonNode execute(CareCommand command);

    JsonNode receipt(long farm, long zone, UUID operation);

    JsonNode plans(long farm, long zone, UUID after, int limit);

    JsonNode tasks(long farm, long zone, UUID after, int limit, LocalDate from, LocalDate to);

    JsonNode plan(long farm, long zone, UUID id);
    JsonNode plan(long farm, long zone, UUID id, UUID replacingPlanId);

    JsonNode eligibility(long farm, long zone, UUID id);

    JsonNode reminder(long farm, long zone);

    JsonNode ruleDetail(long farm, long zone, UUID id, LocalDate day);

    JsonNode executions(long farm, long zone, UUID taskId);

    JsonNode rules(long farm, long zone, UUID after, int limit);
}
