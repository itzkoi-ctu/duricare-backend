package ctu.project.DuriCare.device.dto;

import lombok.Data;

@Data
public class SensorRequest {
    private String zone;
    private Double temperature;
    private Double humidity;
    private Double soil_moisture;
    private Long timestamp;
}
