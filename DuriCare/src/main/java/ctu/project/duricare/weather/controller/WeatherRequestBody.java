package ctu.project.duricare.weather.controller;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;

import ctu.project.duricare.weather.exception.WeatherFailure;
import ctu.project.duricare.weather.service.WeatherJson;

/** Shared bounded request decoder, independent of controller instances. */
final class WeatherRequestBody {
    private WeatherRequestBody() {
    }
    static <T> T read(HttpServletRequest request, Class<T> type) {
        try {
            if (request.getContentLengthLong() > 262144) {
                throw new WeatherFailure(413, "evidence_request_too_large");
            }
            byte[] bytes = request.getInputStream().readNBytes(262145);
            if (bytes.length > 262144) {
                throw new WeatherFailure(413, "evidence_request_too_large");
            }
            return WeatherJson.JSON.readValue(bytes, type);
        } catch (WeatherFailure f) {
            throw f;
        } catch (IOException | RuntimeException invalid) {
            throw WeatherFailure.invalid("invalid_range");
        }
    }
}
