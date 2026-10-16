package ctu.project.DuriCare.device.analytics;

import java.time.*;
import java.util.*;

import ctu.project.DuriCare.auth.CurrentUserContext;
import ctu.project.DuriCare.device.alert.ThresholdPolicy;
import ctu.project.DuriCare.device.entity.Tree;
import ctu.project.DuriCare.device.enums.*;
import ctu.project.DuriCare.device.exception.ResourceNotFoundException;
import ctu.project.DuriCare.device.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
    @org.springframework.security.access.prepost.PreAuthorize("hasRole('ADMIN')")
    public MoistureBacktest.Result backtest(MoistureBacktest.Request request) {
        MoistureBacktest.validate(request, analyzer.now());
        users.assertZoneAccess(request.zoneCode());
        var stage = stage(request.zoneCode());
        var range = policy.getSoilMoistureRange(stage);
        return MoistureBacktest.run(request, load(request.zoneCode(), request.from().minus(Duration.ofHours(analyzer.window(null))), request.to()),
                range == null ? null : range.min(), range == null ? null : range.max(), stage, analyzer, analyzer.now());
    }

    private GrowthStage stage(String code) {
        var zone = zones.findByCode(code).orElseThrow(() -> new ResourceNotFoundException("Zone not found"));
        // Same representative-tree selection as OverviewService and getZoneProfile.
        return trees.findByZoneId(zone.getId()).stream().min(Comparator.comparing(Tree::getId))
                .map(Tree::getGrowthStage).orElse(null);
    }

    private List<MoistureTrendAnalyzer.Reading> load(String code, Instant from, Instant to) {
        var rows = readings.findBySensorZoneCodeAndSensorTypeAndRecordAtBetweenOrderByRecordAtAsc(code, SensorType.SOIL_MOISTURE, from, to,
                org.springframework.data.domain.PageRequest.of(0, 50001));
        if (rows.size() > 50000)
            throw new IllegalArgumentException("Khoảng dữ liệu vượt 50000 số đo; hãy chọn khoảng ngắn hơn");
        return rows.stream().map(r -> new MoistureTrendAnalyzer.Reading(r.getRecordAt(), r.getValue())).toList();
    }
}
