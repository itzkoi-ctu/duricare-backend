package ctu.project.duricare.telemetry.provision.controller;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import ctu.project.duricare.telemetry.mqtt.exception.MqttSoilFailure;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(basePackages = "ctu.project.duricare.telemetry.provision.controller")
public class SensorProvisionAdvice {
    public record Error(String error, String code, List<MqttSoilFailure.Field> fieldErrors) { }

    @ExceptionHandler(MqttSoilFailure.class)
    public ResponseEntity<Error> rejected(MqttSoilFailure failure) {
        return ResponseEntity.status(failure.status()).body(new Error("mqtt_soil_error", failure.getMessage(),
                failure.fields()));
    }
}
