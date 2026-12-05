package ctu.project.duricare.knowledge.importing.ai.controller;

import java.util.List;
import java.util.Map;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.knowledge.importing.ai.exception.AiFailure;
import ctu.project.duricare.knowledge.importing.ai.service.AiSuggestionService;

@RestControllerAdvice(assignableTypes = AiController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
public final class AiAdvice {
    @ExceptionHandler(Exception.class)
    ResponseEntity<Object> error(Exception e) {
        if (e instanceof ForbiddenException || e instanceof AccessDeniedException) {
            return ResponseEntity.status(403).header("Cache-Control", "no-store").body(Map.of("error", "forbidden"));
        }
        int status = e instanceof AiFailure f ? f.status() : 500;
        String code = e instanceof AiFailure f ? f.code() : "internal_error";
        var response = ResponseEntity.status(status).header("Cache-Control", "no-store");
        if (status == 429) {
            response.header("Retry-After", "5");
        }
        return response.body(AiSuggestionService.obj("error", "knowledge_import_ai_error", "code", code, "message",
                "Không thể thực hiện gợi ý AI. Vui lòng kiểm tra trạng thái yêu cầu.", "fieldErrors", List.of()));
    }
}
