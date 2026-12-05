package ctu.project.duricare.telemetry.policy;

import java.util.EnumMap;
import java.util.Map;

import ctu.project.duricare.farm.enums.GrowthStage;

public class SoilThresholdTable {
    private static final Map<GrowthStage, SoilThresholdRule> TABLE = new EnumMap<GrowthStage, SoilThresholdRule>(
            GrowthStage.class);

    static {
        TABLE.put(GrowthStage.KIEN_THIET_CO_BAN, new SoilThresholdRule(65, 80));
        TABLE.put(GrowthStage.XIET_NUOC, new SoilThresholdRule(0, 30));
        TABLE.put(GrowthStage.RA_HOA, new SoilThresholdRule(70, 80));
        TABLE.put(GrowthStage.DAU_TRAI, new SoilThresholdRule(40, 70));
        TABLE.put(GrowthStage.PHAT_TRIEN_TRAI, new SoilThresholdRule(60, 80));
        TABLE.put(GrowthStage.TRUOC_THU_HOACH, new SoilThresholdRule(50, 65));
        TABLE.put(GrowthStage.CHIN_THU_HOACH, new SoilThresholdRule(50, 60));
    }

    public static SoilThresholdRule get(GrowthStage stage) {
        return TABLE.get(stage);
    }
}
