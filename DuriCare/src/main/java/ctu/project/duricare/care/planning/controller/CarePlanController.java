package ctu.project.duricare.care.planning.controller;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

import ctu.project.duricare.care.planning.exception.CarePlanFailure;
import ctu.project.duricare.care.planning.service.CareCommandCodec;
import ctu.project.duricare.care.planning.service.CareCursor;
import ctu.project.duricare.care.planning.service.CareValue;
import ctu.project.duricare.care.planning.service.ICarePlanService;

@RestController
@RequestMapping("/api/v2/care")
@PreAuthorize("hasAnyRole('ADMIN','OWNER')")
public class CarePlanController {
    private final ICarePlanService service;

    public CarePlanController(ICarePlanService service) {
        this.service = service;
    }

    @ModelAttribute
    public void privateResponse(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
    }

    @GetMapping("/capabilities")
    public JsonNode capabilities(@RequestParam String farmId) {
        return service.capabilities(id(farmId));
    }

    @GetMapping("/zones/{zoneId}/context")
    public JsonNode context(@RequestParam String farmId, @PathVariable String zoneId) {
        return service.context(id(farmId), id(zoneId));
    }

    @PostMapping("/operations")
    public JsonNode execute(@RequestBody byte[] body) {
        return service.execute(CareCommandCodec.parse(body));
    }

    @GetMapping("/operations/{operationId}")
    public JsonNode operation(@RequestParam String farmId, @RequestParam String zoneId,
            @PathVariable String operationId) {
        return service.receipt(id(farmId), id(zoneId), CareValue.uuid(operationId));
    }

    @GetMapping("/plans")
    public JsonNode plans(@RequestParam String farmId, @RequestParam String zoneId,
            @RequestParam(defaultValue = "0") String afterId, @RequestParam(defaultValue = "20") int limit) {
        return service.plans(id(farmId), id(zoneId), CareCursor.decode(afterId, "plans", id(farmId), id(zoneId)),
                limit);
    }

    @GetMapping("/plans/{planId}")
    public JsonNode plan(@RequestParam String farmId, @RequestParam(required = false) String zoneId,
            @PathVariable String planId, @RequestParam(required = false) String replacingPlanId) {
        return replacingPlanId == null
                ? service.plan(id(farmId), zoneId == null ? 0 : id(zoneId), CareValue.uuid(planId))
                : service.plan(id(farmId), zoneId == null ? 0 : id(zoneId), CareValue.uuid(planId),
                        CareValue.uuid(replacingPlanId));
    }

    @GetMapping("/tasks")
    public JsonNode tasks(@RequestParam String farmId, @RequestParam String zoneId, @RequestParam String from,
            @RequestParam String to, @RequestParam(defaultValue = "0") String afterId,
            @RequestParam(defaultValue = "20") int limit) {
        return service.tasks(id(farmId), id(zoneId), CareCursor.decode(afterId, "tasks", id(farmId), id(zoneId)), limit,
                date(from), date(to));
    }

    @GetMapping("/tasks/{taskId}/eligibility")
    public JsonNode eligibility(@RequestParam String farmId, @RequestParam(required = false) String zoneId,
            @PathVariable String taskId) {
        return service.eligibility(id(farmId), zoneId == null ? 0 : id(zoneId), CareValue.uuid(taskId));
    }

    @GetMapping("/zones/{zoneId}/reminder-preference")
    public JsonNode reminder(@RequestParam String farmId, @PathVariable String zoneId) {
        return service.reminder(id(farmId), id(zoneId));
    }

    @GetMapping("/rules")
    public JsonNode rules(@RequestParam String farmId, @RequestParam String zoneId,
            @RequestParam(defaultValue = "0") String afterId, @RequestParam(defaultValue = "20") int limit) {
        return service.rules(id(farmId), id(zoneId), CareCursor.decode(afterId, "rules", id(farmId), id(zoneId)),
                limit);
    }

    @GetMapping("/rules/{ruleRevisionId}")
    public JsonNode ruleDetail(@RequestParam String farmId, @RequestParam String zoneId,
            @PathVariable String ruleRevisionId, @RequestParam String forDate) {
        return service.ruleDetail(id(farmId), id(zoneId), CareValue.uuid(ruleRevisionId), date(forDate));
    }

    @GetMapping("/tasks/{taskId}/executions")
    public JsonNode executions(@RequestParam String farmId, @RequestParam String zoneId, @PathVariable String taskId) {
        return service.executions(id(farmId), id(zoneId), CareValue.uuid(taskId));
    }

    private static LocalDate date(String value) {
        try {
            LocalDate date = LocalDate.parse(value);
            if (!date.toString().equals(value)) {
                throw new IllegalArgumentException();
            }
            return date;
        } catch (RuntimeException invalid) {
            throw CarePlanFailure.invalid("date");
        }
    }

    private static long id(String value) {
        return CareValue.decimal(value, "id", false);
    }
}
