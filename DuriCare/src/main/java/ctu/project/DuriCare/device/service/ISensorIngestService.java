package ctu.project.DuriCare.device.service;

import ctu.project.DuriCare.device.dto.SensorRequest;
import ctu.project.DuriCare.device.enums.SensorType;

public interface ISensorIngestService {
    void process(SensorRequest payload);
}
