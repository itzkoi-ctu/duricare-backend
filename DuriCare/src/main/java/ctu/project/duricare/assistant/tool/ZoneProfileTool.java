package ctu.project.duricare.assistant.tool;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import ctu.project.duricare.farm.entity.Tree;
import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.farm.repository.TreeRepository;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.telemetry.policy.ThresholdPolicy;

@Component
@RequiredArgsConstructor
@Slf4j
public class ZoneProfileTool {
    private final ZoneRepository zones;
    private final TreeRepository trees;
    private final ThresholdPolicy thresholds;
    private final CurrentUserContext currentUser;

    public record TargetRange(Double targetMin, Double targetMax) {
    }

    public record Profile(String zoneCode, GrowthStage growthStage, String variety, LocalDate plantingDate,
            Map<String, TargetRange> metrics, String error) {
    }

    @Tool(name = "getZoneProfile", description = "Get the zone's actual growthStage, variety, plantingDate and configured metric target ranges. Call FIRST when growth stage is unknown; never guess it. Target ranges are application settings, not source citations: consult searchKnowledge before agronomic judgments.")
    @Transactional(readOnly = true)
    public Profile getZoneProfile(@ToolParam(description = "Exact zone code") String zoneCode) {
        if (!currentUser.allowToolZone("getZoneProfile", zoneCode)) {
            return new Profile(zoneCode, null, null, null, Map.of(), CurrentUserContext.TOOL_REFUSAL);
        }
        log.info("AI tool invoked: getZoneProfile(zoneCode={})", zoneCode);
        var zone = zones.findByCode(zoneCode).orElse(null);
        if (zone == null) {
            return new Profile(zoneCode, null, null, null, Map.of(), "Không tìm thấy khu vực");
        }
        Tree tree = trees.findByZoneId(zone.getId()).stream().min(Comparator.comparing(Tree::getId)).orElse(null);
        GrowthStage stage = tree == null ? null : tree.getGrowthStage();
        Map<String, TargetRange> ranges = new LinkedHashMap<>();
        ranges.put("TEMPERATURE", range(thresholds.getTemperatureRange()));
        ranges.put("HUMIDITY", range(thresholds.getAirHumidityRange()));
        ranges.put("SOIL_MOISTURE", range(thresholds.getSoilMoistureRange(stage)));
        return new Profile(zoneCode, stage, tree == null ? null : tree.getVariety(),
                tree == null ? null : tree.getPlantingDate(), ranges, null);
    }

    private TargetRange range(ThresholdPolicy.ThresholdRange value) {
        return value == null ? new TargetRange(null, null) : new TargetRange(value.min(), value.max());
    }
}
