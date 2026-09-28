package ctu.project.DuriCare.device.alert;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import ctu.project.DuriCare.device.enums.GrowthStage;
import ctu.project.DuriCare.device.enums.MetricStatus;
import ctu.project.DuriCare.device.enums.SensorType;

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
        if (value == null || Double.isNaN(value) || type == null) {
            return false;
        }
        return switch (type) {
            case TEMPERATURE -> value >= tempPlausibleMin && value <= tempPlausibleMax;
            case HUMIDITY -> value >= humPlausibleMin && value <= humPlausibleMax;
            case SOIL_MOISTURE -> value >= soilPlausibleMin && value <= soilPlausibleMax;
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
