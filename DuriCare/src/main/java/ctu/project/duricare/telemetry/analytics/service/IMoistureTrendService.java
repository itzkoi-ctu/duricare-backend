package ctu.project.duricare.telemetry.analytics.service;

import ctu.project.duricare.telemetry.analytics.dto.MoistureTrendResult;

public interface IMoistureTrendService {
    MoistureTrendResult analyze(String zoneCode, Integer windowHours);

    MoistureBacktest.Result backtest(MoistureBacktest.Request request);
}
