package ctu.project.duricare.telemetry.analytics.service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import ctu.project.duricare.farm.enums.GrowthStage;

import static ctu.project.duricare.telemetry.analytics.dto.MoistureTrendResult.Confidence;
import static ctu.project.duricare.telemetry.analytics.dto.MoistureTrendResult.State;

/**
 * Forward-only observations; unobserved crossings are censored, never assigned zero error.
 */
public final class MoistureBacktest {
    private MoistureBacktest() {
    }

    public record Request(@NotBlank String zoneCode, @NotNull Instant from, @NotNull Instant to,
            @NotNull @DecimalMin("0.25") @DecimalMax("168") Double stepHours) {
    }

    public record Step(Instant at, State state, Confidence confidence, Instant projectedAt, Instant observedCrossingAt,
            Double absoluteErrorHours) {
    }

    public record Result(Double maeHours, double coverage, double evaluationCoverage, int steps, int predictions,
            int evaluatedPredictions, int censoredPredictions, Map<Confidence, Integer> countsPerConfidence,
            List<Step> results, List<String> notes) {
    }

    public static Result run(Request request, List<MoistureTrendAnalyzer.Reading> data, Double min, Double max,
            GrowthStage stage, MoistureTrendAnalyzer analyzer, Instant now) {
        validate(request, now);
        var ordered = data.stream().filter(r -> r.at() != null && !r.at().isAfter(request.to()))
                .sorted(Comparator.comparing(MoistureTrendAnalyzer.Reading::at)).toList();
        var observedReadings = analyzer.acceptedObservations(ordered);
        long stepMillis = Math.round(request.stepHours() * 3600000);
        var counts = new EnumMap<Confidence, Integer>(Confidence.class);
        for (var c : Confidence.values()) {
            counts.put(c, 0);
        }
        var results = new ArrayList<Step>();
        int predictions = 0, evaluated = 0;
        double totalError = 0;
        for (Instant at = request.from(); !at.isAfter(request.to()); at = at.plusMillis(stepMillis)) {
            // analyzeAt filters every timestamp to <=at, including quality/event detection.
            var trend = analyzer.analyzeAt(ordered, min, max, stage, analyzer.window(null), at);
            counts.merge(trend.confidence(), 1, Integer::sum);
            Instant observed = null;
            Double error = null;
            if (trend.state() == State.DRYING) {
                predictions++;
                for (var r : observedReadings) {
                    if (r.at().isAfter(at) && r.value() <= min) {
                        observed = r.at();
                        break;
                    }
                }
                if (observed != null) {
                    error = Math.abs(Duration.between(trend.projectedAt(), observed).toMillis() / 3600000.0);
                    totalError += error;
                    evaluated++;
                }
            }
            results.add(new Step(at, trend.state(), trend.confidence(), trend.projectedAt(), observed, error));
        }
        return new Result(evaluated == 0 ? null : totalError / evaluated, predictions / (double) results.size(),
                predictions == 0 ? 0 : evaluated / (double) predictions, results.size(), predictions, evaluated,
                predictions - evaluated, Collections.unmodifiableMap(counts), List.copyOf(results),
                List.of("Kết quả trên dữ liệu mô phỏng không phải bằng chứng độ chính xác thực địa; công cụ dành cho dữ liệu thật sau này.",
                        "coverage = số bước có dự báo / tổng bước; evaluationCoverage = dự báo có quan sát chạm ngưỡng / số dự báo.",
                        "Mốc chạm ngưỡng là lần đo đầu tiên <= targetMin sau lọc giá trị lỗi, trùng và spike, không phải thời điểm liên tục chính xác; dữ liệu thưa có thể làm MAE lớn hơn.",
                        "Chỉ quan sát đến to; không thấy chạm ngưỡng được tính censored và không tham gia MAE. Tưới/mưa sau dự báo vẫn ảnh hưởng sai số.",
                        "Dùng giai đoạn/ngưỡng hiện tại cho toàn kỳ vì chưa có lịch sử thay đổi giai đoạn; không đánh giá xuyên kỳ đổi giai đoạn."));
    }

    public static void validate(Request r, Instant now) {
        if (r == null || r.zoneCode() == null || r.zoneCode().isBlank() || r.from() == null || r.to() == null
                || r.stepHours() == null || !Double.isFinite(r.stepHours()) || r.stepHours() < .25
                || r.stepHours() > 168 || !r.to().isAfter(r.from()) || r.to().isAfter(now)
                || Duration.between(r.from(), r.to()).compareTo(Duration.ofDays(90)) > 0
                || Duration.between(r.from(), r.to()).toMillis() / (r.stepHours() * 3600000) + 1 > 1000) {
            throw new IllegalArgumentException(
                    "Khoảng backtest phải trong quá khứ, tối đa 90 ngày và 1000 bước; stepHours từ 0.25 đến 168");
        }
    }
}
