package ctu.project.duricare.telemetry.analytics.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.telemetry.analytics.config.MoistureTrendProperties;
import ctu.project.duricare.telemetry.analytics.dto.MoistureTrendResult;

import static ctu.project.duricare.telemetry.analytics.dto.MoistureTrendResult.Confidence;
import static ctu.project.duricare.telemetry.analytics.dto.MoistureTrendResult.DataQuality;
import static ctu.project.duricare.telemetry.analytics.dto.MoistureTrendResult.State;

/**
 * Deterministic OLS; no database, network or LLM. analyzeAt is also used by backtests.
 * Confidence is a quality rubric, NOT a calibrated probability or agronomic validation.
 * Insufficient: missing target/stage, invalid latest point, stale/stuck current sensor,
 * short/sparse segment, gap above limit, or R2 below configured minimum.
 * HIGH: R2>=.9, span>=24h, window coverage>=.8, segment coverage>=.8, no quality exclusions.
 * MEDIUM: R2>=.75, span>=12h, both coverages>=.5, excluded spikes<=5%, no invalid values.
 * LOW: passes minimum gates but fails the above rubrics. All forecasts assume no new
 * watering/rain and unchanged stage/rate. hoursToLower is measured FROM currentReadingAt,
 * not from the HTTP request; projectedAt uses that same origin (never reset stale timestamps).
 * Coverage counts unique usable timestamps / (floor(duration/expected interval)+1), capped at 1.
 * Exact repeated values count as stuck; no rounding is applied to sensor inputs.
 * A spike point differs from the last accepted value by >spikePoints; it is excluded.
 * This deliberately cannot distinguish a very large genuine wetting step from a fault:
 * report exclusions and withhold forecasts when the latest observation is excluded.
 * Events are rises >=eventRisePoints from ANY accepted preceding point within eventWindowHours.
 * Fit starts at the last detected rise endpoint, conservatively excluding the wetting ramp.
 */
@Component
public class MoistureTrendAnalyzer {
    public record Reading(Instant at, Double value) {
    }

    private final MoistureTrendProperties config;
    private final Clock clock;

    public MoistureTrendAnalyzer(MoistureTrendProperties config, @Qualifier("moistureAnalyticsClock") Clock clock) {
        this.config = config;
        this.clock = clock;
    }

    public Instant now() {
        return clock.instant();
    }

    public int window(Integer requested) {
        int hours = requested == null ? config.getWindowHours() : requested;
        if (hours < 1 || hours > 168) {
            throw new IllegalArgumentException("windowHours phải từ 1 đến 168");
        }
        return hours;
    }

    public MoistureTrendResult analyze(List<Reading> readings, Double min, Double max, GrowthStage stage,
            Integer hours) {
        return analyzeAt(readings, min, max, stage, window(hours), now());
    }

    public MoistureTrendResult analyzeAt(List<Reading> input, Double min, Double max, GrowthStage stage, int hours,
            Instant asOf) {
        window(hours);
        Instant from = asOf.minus(Duration.ofHours(hours));
        List<Reading> raw = input.stream()
                .filter(r -> r != null && r.at() != null && !r.at().isBefore(from) && !r.at().isAfter(asOf))
                .sorted(Comparator.comparing(Reading::at)).toList();
        var notes = new ArrayList<String>();
        var cleaned = clean(raw);
        var accepted = cleaned.readings();
        int invalid = cleaned.invalid(), duplicates = cleaned.duplicates(), spikes = cleaned.spikes();
        var conflicts = cleaned.conflicts();
        return fit(raw, accepted, min, max, stage, hours, asOf, notes, invalid, duplicates, spikes, conflicts);
    }

    private record Cleaned(List<Reading> readings, int invalid, int duplicates, int spikes, Set<Instant> conflicts) {
    }

    private Cleaned clean(List<Reading> raw) {
        var unique = new TreeMap<Instant, Reading>();
        int invalid = 0, duplicates = 0;
        // Conflicting duplicate timestamp: discard it entirely, rather than choose a database row arbitrarily.
        var conflicts = new HashSet<Instant>();
        for (var r : raw) {
            if (!valid(r.value())) {
                invalid++;
                conflicts.add(r.at());
                continue;
            }
            var previous = unique.putIfAbsent(r.at(), r);
            if (previous != null) {
                duplicates++;
                if (!previous.value().equals(r.value())) {
                    conflicts.add(r.at());
                }
            }
        }
        conflicts.forEach(unique::remove);
        var accepted = new ArrayList<Reading>();
        int spikes = 0;
        for (var r : unique.values()) {
            if (!accepted.isEmpty()
                    && Math.abs(r.value() - accepted.get(accepted.size() - 1).value()) > config.getSpikePoints()) {
                spikes++;
                continue;
            }
            accepted.add(r);
        }
        return new Cleaned(accepted, invalid, duplicates, spikes, conflicts);
    }

    /**
     * Same causal quality exclusions for observed crossings; no synthetic/interpolated ground truth.
     */
    List<Reading> acceptedObservations(List<Reading> input) {
        return clean(input.stream().filter(r -> r != null && r.at() != null).sorted(Comparator.comparing(Reading::at))
                .toList()).readings();
    }

    private MoistureTrendResult fit(List<Reading> raw, List<Reading> accepted, Double min, Double max,
            GrowthStage stage, int hours, Instant asOf, List<String> notes, int invalid, int duplicates, int spikes,
            Set<Instant> conflicts) {
        int start = 0, events = 0;
        // Sliding minimum is bounded to two hours; chronological comparison has no future leakage.
        Deque<Integer> minima = new ArrayDeque<>();
        for (int i = 0; i < accepted.size(); i++) {
            Reading r = accepted.get(i);
            while (!minima.isEmpty()
                    && hours(accepted.get(minima.peekFirst()).at(), r.at()) > config.getEventWindowHours()) {
                minima.removeFirst();
            }
            if (!minima.isEmpty() && i > 0 && r.value() > accepted.get(i - 1).value()
                    && r.value() - accepted.get(minima.peekFirst()).value() >= config.getEventRisePoints()) {
                if (events == 0 || i > start + 1) {
                    events++;
                }
                start = i;
            }
            while (!minima.isEmpty() && accepted.get(minima.peekLast()).value() >= r.value()) {
                minima.removeLast();
            }
            minima.addLast(i);
        }
        List<Reading> segment = accepted.subList(start, accepted.size());
        Reading latest = accepted.isEmpty() ? null : accepted.get(accepted.size() - 1);
        Instant segmentStart = segment.isEmpty() ? null : segment.get(0).at();
        double span = segment.isEmpty() ? 0 : hours(segmentStart, latest.at());
        double coverage = coverage(accepted.size(), hours * 60.0);
        double segmentCoverage = coverage(segment.size(), span * 60);
        double maxGap = 0;
        for (int i = 1; i < accepted.size(); i++) {
            maxGap = Math.max(maxGap, hours(accepted.get(i - 1).at(), accepted.get(i).at()) * 60);
        }
        double segmentGap = 0;
        for (int i = 1; i < segment.size(); i++) {
            segmentGap = Math.max(segmentGap, hours(segment.get(i - 1).at(), segment.get(i).at()) * 60);
        }
        int repeated = 1;
        boolean stuck = false;
        for (int i = 1; i < segment.size(); i++) {
            repeated = segment.get(i).value().equals(segment.get(i - 1).value()) ? repeated + 1 : 1;
            if (repeated >= config.getStuckConsecutive()) {
                stuck = true;
            }
        }
        Double age = latest == null ? null : hours(latest.at(), asOf) * 60;
        var quality = new DataQuality(raw.size(), accepted.size(), segment.size(), coverage, segmentCoverage, maxGap,
                age, stuck, spikes, invalid, duplicates, events, events == 0 ? null : segmentStart, span);
        if (spikes > 0) {
            notes.add("Đã loại " + spikes
                    + " điểm nhảy bất thường khỏi phép khớp; có thể là lỗi hoặc một lần tưới tăng quá mạnh.");
        }
        if (invalid > 0) {
            notes.add("Có giá trị ngoài khoảng vật lý 0–100% hoặc không hữu hạn.");
        }
        if (duplicates > 0 || !conflicts.isEmpty()) {
            notes.add("Có mốc thời gian trùng; mốc có giá trị mâu thuẫn đã bị loại.");
        }
        if (events > 0) {
            notes.add("Chỉ khớp đoạn sau lần tăng ẩm cuối; cảm biến không phân biệt được tưới và mưa.");
        }
        if (stuck) {
            notes.add("Cảm biến có chuỗi giá trị giống hệt nhau: nghi bị kẹt.");
        }
        if (age == null || age > config.getMaxReadingAgeMinutes()) {
            notes.add("Thiếu số đo mới đủ gần thời điểm đánh giá.");
        }
        boolean badLatest = latest == null || (!raw.isEmpty() && !latest.at().equals(raw.get(raw.size() - 1).at()));
        if (badLatest) {
            notes.add("Không có số đo cuối hợp lệ; không thay thế bằng ngoại suy.");
        }
        if (min == null || max == null || !valid(min) || !valid(max) || min > max || stage == null) {
            notes.add("Thiếu giai đoạn hoặc ngưỡng cấu hình hợp lệ.");
        }
        if (segment.size() < config.getMinPoints() || span < config.getMinSpanHours()) {
            notes.add("Không đủ số điểm hoặc độ dài đoạn khô.");
        }
        if (coverage < config.getMinCoverage() || segmentCoverage < config.getMinCoverage()
                || segmentGap > config.getMaxGapMinutes()) {
            notes.add("Dữ liệu thưa hoặc khoảng trống quá lớn.");
        }
        if (badLatest || stuck || age > config.getMaxReadingAgeMinutes() || min == null || max == null || !valid(min)
                || !valid(max) || min > max || stage == null || segment.size() < config.getMinPoints()
                || span < config.getMinSpanHours() || coverage < config.getMinCoverage()
                || segmentCoverage < config.getMinCoverage() || segmentGap > config.getMaxGapMinutes()) {
            return result(latest, min, max, stage, asOf, null, null, segmentStart, quality, State.INSUFFICIENT_DATA,
                    null, null, Confidence.INSUFFICIENT_DATA, notes);
        }
        double mx = 0, my = 0;
        for (var r : segment) {
            mx += hours(segmentStart, r.at());
            my += r.value();
        }
        mx /= segment.size();
        my /= segment.size();
        double xx = 0, xy = 0, yy = 0;
        for (var r : segment) {
            double x = hours(segmentStart, r.at()) - mx, y = r.value() - my;
            xx += x * x;
            xy += x * y;
            yy += y * y;
        }
        double slope = xy / xx;
        double r2 = yy < 1e-12 ? 1 : Math.max(0, Math.min(1, xy * xy / (xx * yy)));
        if (r2 < config.getMinR2()) {
            notes.add("R² thấp hơn mức tối thiểu; không có xu hướng tuyến tính đáng tin cậy.");
            return result(latest, min, max, stage, asOf, null, null, segmentStart, quality, State.INSUFFICIENT_DATA,
                    null, null, Confidence.INSUFFICIENT_DATA, notes);
        }
        boolean clean = spikes == 0 && invalid == 0 && duplicates == 0 && conflicts.isEmpty();
        Confidence confidence = r2 >= .9 && span >= 24 && coverage >= .8 && segmentCoverage >= .8 && clean
                ? Confidence.HIGH
                : r2 >= .75 && span >= 12 && coverage >= .5 && segmentCoverage >= .5 && invalid == 0
                        && conflicts.isEmpty() && spikes <= raw.size() * .05 ? Confidence.MEDIUM : Confidence.LOW;
        State state = latest.value() <= min ? State.ALREADY_BELOW : slope >= -1e-9 ? State.NOT_DRYING : State.DRYING;
        Double eta = state == State.DRYING ? (latest.value() - min) / Math.abs(slope) : null;
        Instant projected = eta == null ? null : latest.at().plusMillis(Math.round(eta * 3600000));
        notes.add(
                "Dự báo có điều kiện: tốc độ khô và giai đoạn không đổi, không có tưới hoặc mưa mới; không phải xác suất đã được hiệu chuẩn.");
        notes.add(
                "hoursToLower tính từ currentReadingAt, dùng ngưỡng cấu hình của hệ thống, không phải khuyến cáo nông học độc lập.");
        return result(latest, min, max, stage, asOf, slope, r2, segmentStart, quality, state, eta, projected,
                confidence, notes);
    }

    private MoistureTrendResult result(Reading last, Double min, Double max, GrowthStage stage, Instant asOf,
            Double slope, Double r2, Instant start, DataQuality quality, State state, Double eta, Instant projected,
            Confidence confidence, List<String> notes) {
        return new MoistureTrendResult(last == null ? null : last.value(), min, max, stage, asOf,
                last == null ? null : last.at(), slope, r2, start, quality.pointsUsed(), state, eta, projected,
                confidence, quality, List.copyOf(notes));
    }

    private boolean valid(Double n) {
        return n != null && Double.isFinite(n) && n >= 0 && n <= 100;
    }

    private double coverage(int n, double minutes) {
        return Math.min(1, n / (Math.floor(minutes / config.getExpectedIntervalMinutes()) + 1));
    }

    private static double hours(Instant a, Instant b) {
        return Duration.between(a, b).toMillis() / 3600000.0;
    }
}
