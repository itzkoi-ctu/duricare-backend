package ctu.project.duricare.telemetry.analytics.service;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ctu.project.duricare.farm.entity.Tree;
import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.farm.repository.TreeRepository;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.platform.exception.ResourceNotFoundException;
import ctu.project.duricare.telemetry.analytics.dto.MoistureTrendResult;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.policy.ThresholdPolicy;
import ctu.project.duricare.telemetry.repository.SensorReadingRepository;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MoistureTrendService implements IMoistureTrendService {
    private final SensorReadingRepository readings;
    private final ZoneRepository zones;
    private final TreeRepository trees;
    private final ThresholdPolicy policy;
    private final CurrentUserContext users;
    private final MoistureTrendAnalyzer analyzer;

    @Override
    public MoistureTrendResult analyze(String zoneCode, Integer windowHours) {
        users.assertZoneAccess(zoneCode);
        int hours = analyzer.window(windowHours);
        Instant now = analyzer.now();
        var stage = stage(zoneCode);
        var range = policy.getSoilMoistureRange(stage);
        return analyzer.analyzeAt(load(zoneCode, now.minus(Duration.ofHours(hours)), now),
                range == null ? null : range.min(), range == null ? null : range.max(), stage, hours, now);
    }

    @Override
    @PreAuthorize("hasRole('ADMIN')")
    public MoistureBacktest.Result backtest(MoistureBacktest.Request request) {
        MoistureBacktest.validate(request, analyzer.now());
        users.assertZoneAccess(request.zoneCode());
        var stage = stage(request.zoneCode());
        var range = policy.getSoilMoistureRange(stage);
        return MoistureBacktest.run(request,
                load(request.zoneCode(), request.from().minus(Duration.ofHours(analyzer.window(null))), request.to()),
                range == null ? null : range.min(), range == null ? null : range.max(), stage, analyzer,
                analyzer.now());
    }

    private GrowthStage stage(String code) {
        var zone = zones.findByCode(code).orElseThrow(() -> new ResourceNotFoundException("Zone not found"));
        // Same representative-tree selection as OverviewService and getZoneProfile.
        return trees.findByZoneId(zone.getId()).stream().min(Comparator.comparing(Tree::getId))
                .map(Tree::getGrowthStage).orElse(null);
    }

    private List<MoistureTrendAnalyzer.Reading> load(String code, Instant from, Instant to) {
        var rows = readings.findBySensorZoneCodeAndSensorTypeAndRecordAtBetweenOrderByRecordAtAsc(code,
                SensorType.SOIL_MOISTURE, from, to, PageRequest.of(0, 50001));
        if (rows.size() > 50000) {
            throw new IllegalArgumentException("Khoảng dữ liệu vượt 50000 số đo; hãy chọn khoảng ngắn hơn");
        }
        return rows.stream().map(r -> new MoistureTrendAnalyzer.Reading(r.getRecordAt(), r.getValue())).toList();
    }
}
