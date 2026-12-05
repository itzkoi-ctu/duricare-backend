package ctu.project.duricare.knowledge.governance.controller;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Type;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.persistence.OptimisticLockException;

import lombok.extern.slf4j.Slf4j;
import org.springframework.core.MethodParameter;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;

import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.knowledge.governance.dto.GovernanceDtos;
import ctu.project.duricare.knowledge.governance.exception.GovernanceException;

@RestControllerAdvice(assignableTypes = {KnowledgeDraftController.class, KnowledgeReviewController.class})
@Order(Ordered.HIGHEST_PRECEDENCE)
@Slf4j
public class GovernanceHttpAdvice extends RequestBodyAdviceAdapter {
    public static final int MAX_BYTES = 2 * 1024 * 1024;

    @Override
    public boolean supports(MethodParameter p, Type t, Class<? extends HttpMessageConverter<?>> c) {
        return true;
    }

    @Override
    public HttpInputMessage beforeBodyRead(HttpInputMessage input, MethodParameter p, Type t,
            Class<? extends HttpMessageConverter<?>> c) throws IOException {
        if (input.getHeaders().getContentLength() > MAX_BYTES) {
            throw new GovernanceException(413, "request_too_large");
        }
        byte[] bytes = input.getBody().readNBytes(MAX_BYTES + 1);
        if (bytes.length > MAX_BYTES) {
            throw new GovernanceException(413, "request_too_large");
        }
        return new HttpInputMessage() {
            public HttpHeaders getHeaders() {
                return input.getHeaders();
            }

            public InputStream getBody() {
                return new ByteArrayInputStream(bytes);
            }
        };
    }

    @ExceptionHandler(GovernanceException.class)
    ResponseEntity<Map<String, Object>> governance(GovernanceException e) {
        var body = new LinkedHashMap<String, Object>();
        body.put("error",
                e.getStatus() == 503
                        ? "unavailable"
                        : e.getStatus() == 409
                                ? "conflict"
                                : e.getStatus() == 404
                                        ? "not_found"
                                        : e.getStatus() == 413 ? "request_too_large" : "validation");
        body.put("code", e.getCode());
        body.put("message",
                e.getStatus() == 503
                        ? "Chức năng tri thức tạm thời chưa sẵn sàng."
                        : e.getStatus() == 409
                                ? "Hồ sơ đã thay đổi. Vui lòng tải lại và kiểm tra trước khi thực hiện lại."
                                : e.getStatus() == 404
                                        ? "Không tìm thấy hồ sơ hoặc phiên bản."
                                        : e.getStatus() == 413
                                                ? "Dữ liệu gửi vượt quá 2 MiB."
                                                : "Thông tin bản nháp không hợp lệ.");
        if (e.getStatus() == 400) {
            body.put("fieldErrors", e.getFields().isEmpty()
                    ? List.of(new GovernanceDtos.FieldError("request", e.getCode(), "Vui lòng kiểm tra dữ liệu gửi."))
                    : e.getFields());
        }
        return ResponseEntity.status(e.getStatus()).body(body);
    }

    @ExceptionHandler({ForbiddenException.class, AccessDeniedException.class})
    ResponseEntity<Map<String, Object>> forbidden(RuntimeException e) {
        return ResponseEntity.status(403).body(Map.of("error", "forbidden"));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class})
    ResponseEntity<Map<String, Object>> invalid(Exception e) {
        return governance(new GovernanceException(400, "invalid_request"));
    }

    @ExceptionHandler({ObjectOptimisticLockingFailureException.class, OptimisticLockException.class})
    ResponseEntity<Map<String, Object>> stale(RuntimeException e) {
        return governance(GovernanceException.conflict("stale_version"));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Map<String, Object>> failure(Exception e) {
        log.error("Knowledge draft request failed type={}", e.getClass().getSimpleName());
        return ResponseEntity.status(500)
                .body(Map.of("error", "internal_error", "message", "Không thể xử lý hồ sơ lúc này."));
    }
}
