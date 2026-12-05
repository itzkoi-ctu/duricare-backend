package ctu.project.duricare.telemetry.source.service;

import java.util.Map;

public interface IZoneSourceReader {
    Map<String, Object> nodes(Map<String, String[]> query);
    Map<String, Object> status(String zone, Map<String, String[]> query);
    Map<String, Object> assignments(String zone, Map<String, String[]> query);
}
