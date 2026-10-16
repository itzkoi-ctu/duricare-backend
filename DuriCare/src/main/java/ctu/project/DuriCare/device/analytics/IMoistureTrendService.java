package ctu.project.DuriCare.device.analytics;

public interface IMoistureTrendService {
    MoistureTrendResult analyze(String zoneCode, Integer windowHours);

    MoistureBacktest.Result backtest(MoistureBacktest.Request request);
}
