package ctu.project.duricare.telemetry.policy;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.telemetry.dto.MetricStatus;
import ctu.project.duricare.telemetry.dto.SensorType;

@Component
public class ThresholdPolicy {
    public static final double TEMP_MIN = 24.0;
    public static final double TEMP_MAX = 30.0;
    public static final double AIR_HUM_MIN = 75.0;
    public static final double AIR_HUM_MAX = 85.0;

    @Value("${overview.plausible.temperature.min:5.0}")
    private double tempPlausibleMin = 5.0;

    @Value("${overview.plausible.temperature.max:50.0}")
    private double tempPlausibleMax = 50.0;

    @Value("${overview.plausible.humidity.min:0.0}")
    private double humPlausibleMin = 0.0;

    @Value("${overview.plausible.humidity.max:100.0}")
    private double humPlausibleMax = 100.0;

    @Value("${overview.plausible.soil.min:0.0}")
    private double soilPlausibleMin = 0.0;

    @Value("${overview.plausible.soil.max:100.0}")
    private double soilPlausibleMax = 100.0;

    @Value("${soil-chemistry.plausible.ph.min:0}")
    private double phMin = 0;
    @Value("${soil-chemistry.plausible.ph.max:14}")
    private double phMax = 14;
    @Value("${soil-chemistry.plausible.ec.min:0}")
    private double ecMin = 0;
    @Value("${soil-chemistry.plausible.ec.max:1.7976931348623157E308}")
    private double ecMax = Double.MAX_VALUE;
    @Value("${soil-chemistry.plausible.n.min:0}")
    private double nMin = 0;
    @Value("${soil-chemistry.plausible.n.max:1.7976931348623157E308}")
    private double nMax = Double.MAX_VALUE;
    @Value("${soil-chemistry.plausible.p.min:0}")
    private double pMin = 0;
    @Value("${soil-chemistry.plausible.p.max:1.7976931348623157E308}")
    private double pMax = Double.MAX_VALUE;
    @Value("${soil-chemistry.plausible.k.min:0}")
    private double kMin = 0;
    @Value("${soil-chemistry.plausible.k.max:1.7976931348623157E308}")
    private double kMax = Double.MAX_VALUE;
    @Value("${soil-chemistry.plausible.battery.min:0}")
    private double batteryMin = 0;
    @Value("${soil-chemistry.plausible.battery.max:60}")
    private double batteryMax = 60;

    public record ThresholdRange(Double min, Double max) {
        public boolean isBelow(double value) {
            return min != null && value < min;
        }

        public boolean isAbove(double value) {
            return max != null && value > max;
        }

        public boolean isInRange(double value) {
            return (min == null || value >= min) && (max == null || value <= max);
        }
    }

    public double getTemperatureMin() {
        return TEMP_MIN;
    }

    public double getTemperatureMax() {
        return TEMP_MAX;
    }

    public double getAirHumidityMin() {
        return AIR_HUM_MIN;
    }

    public double getAirHumidityMax() {
        return AIR_HUM_MAX;
    }

    public SoilThresholdRule getSoilMoistureThreshold(GrowthStage stage) {
        if (stage == null) {
            return null;
        }
        return SoilThresholdTable.get(stage);
    }

    public ThresholdRange getTemperatureRange() {
        return new ThresholdRange(TEMP_MIN, TEMP_MAX);
    }

    public ThresholdRange getAirHumidityRange() {
        return new ThresholdRange(AIR_HUM_MIN, AIR_HUM_MAX);
    }

    public ThresholdRange getSoilMoistureRange(GrowthStage stage) {
        SoilThresholdRule rule = getSoilMoistureThreshold(stage);
        return rule != null ? new ThresholdRange(rule.minPercent(), rule.maxPercent()) : null;
    }

    public MetricStatus evaluateStatus(double value, ThresholdRange range) {
        if (range == null) {
            return MetricStatus.NORMAL;
        }
        if (range.isBelow(value)) {
            return MetricStatus.LOW;
        }
        if (range.isAbove(value)) {
            return MetricStatus.HIGH;
        }
        return MetricStatus.NORMAL;
    }

    public boolean isPlausible(SensorType type, Double value) {
        if (value == null || !Double.isFinite(value) || type == null) {
            return false;
        }
        return switch (type) {
            case TEMPERATURE -> value >= tempPlausibleMin && value <= tempPlausibleMax;
            case HUMIDITY -> value >= humPlausibleMin && value <= humPlausibleMax;
            case SOIL_MOISTURE -> value >= soilPlausibleMin && value <= soilPlausibleMax;
            case SOIL_PH -> value >= phMin && value <= phMax;
            case SOIL_EC -> value >= ecMin && value <= ecMax;
            case SOIL_N -> value >= nMin && value <= nMax;
            case SOIL_P -> value >= pMin && value <= pMax;
            case SOIL_K -> value >= kMin && value <= kMax;
            case BATTERY_VOLTAGE -> value >= batteryMin && value <= batteryMax;
        };
    }

    public ThresholdRange getPlausibleTemperatureRange() {
        return new ThresholdRange(tempPlausibleMin, tempPlausibleMax);
    }

    public ThresholdRange getPlausibleHumidityRange() {
        return new ThresholdRange(humPlausibleMin, humPlausibleMax);
    }

    public ThresholdRange getPlausibleSoilMoistureRange() {
        return new ThresholdRange(soilPlausibleMin, soilPlausibleMax);
    }

    public void setPlausibleTemperature(double min, double max) {
        this.tempPlausibleMin = min;
        this.tempPlausibleMax = max;
    }

    public void setPlausibleHumidity(double min, double max) {
        this.humPlausibleMin = min;
        this.humPlausibleMax = max;
    }

    public void setPlausibleSoil(double min, double max) {
        this.soilPlausibleMin = min;
        this.soilPlausibleMax = max;
    }
}
