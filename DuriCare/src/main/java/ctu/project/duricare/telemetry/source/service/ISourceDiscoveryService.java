package ctu.project.duricare.telemetry.source.service;

import java.util.Map;

import static ctu.project.duricare.telemetry.source.dto.SourceDiscoveryDtos.Inventory;
import static ctu.project.duricare.telemetry.source.dto.SourceDiscoveryDtos.Provider;
import static ctu.project.duricare.telemetry.source.dto.SourceDiscoveryDtos.Stream;

public interface ISourceDiscoveryService {
    Inventory<Provider> providers(Map<String, String[]> query);
    Inventory<Stream> streams(Map<String, String[]> query);
    Stream detail(String id, Map<String, String[]> query);
    Map<String, Object> contract(Map<String, String[]> query);
}
