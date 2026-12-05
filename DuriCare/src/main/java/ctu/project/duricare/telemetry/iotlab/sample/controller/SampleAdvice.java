package ctu.project.duricare.telemetry.iotlab.sample.controller;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import ctu.project.duricare.telemetry.iotlab.sample.exception.SampleFailure;

@RestControllerAdvice(assignableTypes = SampleController.class)
public class SampleAdvice {
    @ExceptionHandler(SampleFailure.class)
    public ResponseEntity<Map<String, Object>> failure(SampleFailure e) {
        var body = new LinkedHashMap<String, Object>();
        body.put("code", e.code);
        if (e.operationId != null) {
            body.put("operationId", e.operationId.toString());
        }
        return ResponseEntity.status(e.status).cacheControl(CacheControl.noStore()).body(body);
    }
}
