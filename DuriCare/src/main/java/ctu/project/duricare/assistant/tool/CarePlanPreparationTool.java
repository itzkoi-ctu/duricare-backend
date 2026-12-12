package ctu.project.duricare.assistant.tool;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import ctu.project.duricare.assistant.dto.CarePreparationResult;
import ctu.project.duricare.assistant.service.CareActionProjection;

/** Read-only chat entry point; no care mutation or provider client dependency. */
@Component
public final class CarePlanPreparationTool {
    private final CareActionProjection preparation;

    public CarePlanPreparationTool(CareActionProjection preparation) {
        this.preparation = preparation;
    }

    @Tool(name = "prepareCarePlan", description = "Prepare a care-planning FORM only when the user asks to schedule or plan garden care. Optional windowDays is an integer from 1 to 30, or null when unspecified. This does NOT create an AI proposal, draft, calendar, dose, reminder or device command. The user must choose farm/zone and explicitly confirm every later operation in the UI. Never claim a schedule was created by this tool; do not use it for ordinary agronomic questions or unattended assessment.")
    public CarePreparationResult prepareCarePlan(
            @ToolParam(required = false, description = "Requested number of days, integer 1..30 or null") Integer windowDays,
            ToolContext context) {
        return preparation.prepare(windowDays, context);
    }
}
