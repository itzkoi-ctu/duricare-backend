package ctu.project.duricare.platform.controller;

import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.HandlerMapping;

import ctu.project.duricare.assistant.controller.AgentTestController;
import ctu.project.duricare.telemetry.controller.SensorReadingController;

/**
 * Safe conversion errors for the two parameterized history methods only.
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = {SensorReadingController.class, AgentTestController.class})
public class HistoryParameterAdvice {
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Map<String, String>> invalidParameter(MethodArgumentTypeMismatchException exception,
            HttpServletRequest request) {
        Object handler = request.getAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE);
        if (!(handler instanceof HandlerMethod method)
                || !(method.getMethod().getDeclaringClass() == SensorReadingController.class
                        && method.getMethod().getName().equals("getReadings")
                        || method.getMethod().getDeclaringClass() == AgentTestController.class
                                && method.getMethod().getName().equals("messages"))) {
            throw exception;
        }
        String message = switch (exception.getName()) {
            case "from", "to" -> "from and to must be valid ISO-8601 timestamps.";
            case "type" -> "Invalid sensor type.";
            case "id" -> "Conversation id must be a UUID.";
            default -> "Invalid history request parameter.";
        };
        return ResponseEntity.badRequest().body(Map.of("message", message));
    }
}
