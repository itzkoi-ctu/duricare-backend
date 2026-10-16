package ctu.project.DuriCare.device.analytics;

import java.time.Instant;
import java.util.List;

import ctu.project.DuriCare.device.enums.GrowthStage;

public record MoistureTrendResult(Double currentValue, Double targetMin, Double targetMax,
                                  GrowthStage growthStage, Instant asOf, Instant currentReadingAt, Double slopePerHour,
                                  Double r2,
                                  Instant segmentStart, int pointsUsed, State state, Double hoursToLower,
                                  Instant projectedAt,
                                  Confidence confidence, DataQuality dataQuality, List<String> notes) {
    public enum State {DRYING, NOT_DRYING, ALREADY_BELOW, INSUFFICIENT_DATA}

    public enum Confidence {HIGH, MEDIUM, LOW, INSUFFICIENT_DATA}

    public record DataQuality(int pointsInWindow, int validPoints, int pointsUsed, double coverage,
                              double segmentCoverage, double maxGapMinutes, Double lastReadingAgeMinutes,
                              boolean stuckSensor, int spikes, int outOfRangeValues, int duplicateTimestamps,
                              int events, Instant lastEventAt, double segmentSpanHours) {
    }
}
