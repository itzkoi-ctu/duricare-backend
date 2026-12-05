package ctu.project.duricare.weather.controller;

import java.util.List;
import java.util.Map;

import org.springframework.dao.DataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import ctu.project.duricare.weather.exception.WeatherFailure;

@RestControllerAdvice(assignableTypes = {WeatherController.class, WeatherAdminController.class})
public class WeatherHttpAdvice {
    @ExceptionHandler(WeatherFailure.class)
    ResponseEntity<Map<String, Object>> failure(WeatherFailure f) {
        return ResponseEntity.status(f.status()).body(
                Map.of("error", "weather_error", "code", f.code(), "message", f.code(), "fieldErrors", List.of()));
    }
    @ExceptionHandler({MethodArgumentTypeMismatchException.class, MissingServletRequestParameterException.class,
            MissingRequestHeaderException.class})
    ResponseEntity<Map<String, Object>> invalid(Exception invalid) {
        return failure(WeatherFailure.invalid("invalid_range"));
    }
    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<Map<String, Object>> unavailable(Exception unavailable) {
        return failure(WeatherFailure.unavailable());
    }
    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<Map<String, String>> unauthenticated(Exception denied) {
        return ResponseEntity.status(401).body(Map.of("error", "unauthorized"));
    }
}
