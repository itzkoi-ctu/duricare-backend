package ctu.project.duricare.telemetry.provision.controller;

import java.net.URI;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriUtils;

import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.mqtt.exception.MqttSoilFailure;
import ctu.project.duricare.telemetry.provision.dto.SensorProvisionRequest;
import ctu.project.duricare.telemetry.provision.service.ISensorProvisionService;

@RestController
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@RequestMapping("/api/v2/admin/zones/{zoneCode}/sensors")
public class SensorProvisionController {
    private final ISensorProvisionService service;

    @PutMapping(value = "/{sensorType}", consumes = "application/json")
    public ResponseEntity<ISensorProvisionService.Result> provision(@PathVariable String zoneCode,
            @PathVariable String sensorType, @RequestBody byte[] raw) {
        SensorType type;
        try {
            type = SensorType.valueOf(sensorType);
        } catch (IllegalArgumentException invalid) {
            throw MqttSoilFailure.invalid("sensorType");
        }
        var result = service.provision(zoneCode, type, SensorProvisionRequest.parse(raw));
        return result.created() ? ResponseEntity.created(URI.create("/api/zones/"
                + UriUtils.encodePathSegment(result.zoneCode(), java.nio.charset.StandardCharsets.UTF_8)
                + "/sensors")).body(result) : ResponseEntity.ok(result);
    }
}
