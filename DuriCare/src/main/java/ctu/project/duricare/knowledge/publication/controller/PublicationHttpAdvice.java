package ctu.project.duricare.knowledge.publication.controller;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Type;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.MethodParameter;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.knowledge.publication.config.PublicationConfig;
import ctu.project.duricare.knowledge.publication.dto.PublicationDtos;
import ctu.project.duricare.knowledge.publication.exception.PublicationException;

import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.Error;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.PublishRequest;

/**
 * Local strict input policy; does not change legacy Jackson/security configuration.
 */
@RestControllerAdvice(assignableTypes = PublicationController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
@Slf4j
public class PublicationHttpAdvice extends RequestBodyAdviceAdapter implements ResponseBodyAdvice<Object> {
    private final PublicationConfig config;
    private static final int MAX_BYTES = 16 * 1024;
    private static final JsonMapper JSON = JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();

    @Override
    public boolean supports(MethodParameter p, Type type, Class<? extends HttpMessageConverter<?>> converter) {
        return true;
    }

    @Override
    public HttpInputMessage beforeBodyRead(HttpInputMessage input, MethodParameter p, Type type,
            Class<? extends HttpMessageConverter<?>> converter) throws IOException {
        config.requireApi();
        if (input.getHeaders().getContentLength() > MAX_BYTES) {
            throw new PublicationException(413, "request_too_large");
        }
        byte[] bytes = input.getBody().readNBytes(MAX_BYTES + 1);
        if (bytes.length > MAX_BYTES) {
            throw new PublicationException(413, "request_too_large");
        }
        try {
            var tree = JSON.readTree(bytes);
            boolean publish = p.getParameterType() == PublishRequest.class;
            var keys = publish
                    ? Set.of("requestId", "version", "revisionId", "revisionVersion", "reason", "disclosureConfirmed")
                    : Set.of("requestId", "version", "reason");
            if (tree == null || !tree.isObject() || tree.size() != keys.size()) {
                throw PublicationException.invalid();
            }
            for (String key : keys) {
                var value = tree.get(key);
                if (value == null || value.isNull()) {
                    throw PublicationException.invalid();
                }
                if (key.equals("version") || key.equals("revisionVersion")) {
                    if (!value.isIntegralNumber() || !value.canConvertToLong() || value.asLong() < 0
                            || value.asLong() > 9007199254740991L) {
                        throw PublicationException.invalid();
                    }
                } else if (key.equals("disclosureConfirmed")) {
                    if (!value.isBoolean() || !value.asBoolean()) {
                        throw PublicationException.invalid();
                    }
                } else {
                    if (!value.isString()) {
                        throw PublicationException.invalid();
                    }
                    if (key.endsWith("Id")) {
                        var id = UUID.fromString(value.asString());
                        if (!id.toString().equals(value.asString())) {
                            throw PublicationException.invalid();
                        }
                    }
                }
            }
        } catch (PublicationException failure) {
            throw failure;
        } catch (RuntimeException failure) {
            throw PublicationException.invalid();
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

    @Override
    public boolean supports(MethodParameter p, Class<? extends HttpMessageConverter<?>> c) {
        return true;
    }

    @Override
    public Object beforeBodyWrite(Object body, MethodParameter p, MediaType content,
            Class<? extends HttpMessageConverter<?>> converter, ServerHttpRequest request,
            ServerHttpResponse response) {
        response.getHeaders().setCacheControl("no-store");
        return body;
    }

    @ExceptionHandler(PublicationException.class)
    ResponseEntity<PublicationDtos.Error> publication(PublicationException e) {
        String error = switch (e.status()) {
            case 503 -> "unavailable";
            case 409 -> "conflict";
            case 404 -> "not_found";
            case 413 -> "request_too_large";
            case 500 -> "internal_error";
            default -> "validation";
        };
        String message = switch (e.status()) {
            case 503 -> "Chức năng xuất bản hiện chưa sẵn sàng.";
            case 409 -> "Trạng thái đã thay đổi. Vui lòng tải lại và xác nhận lại.";
            case 404 -> "Không tìm thấy yêu cầu hoặc bản xuất bản.";
            case 413 -> "Dữ liệu gửi vượt quá giới hạn.";
            case 500 -> "Không thể xử lý yêu cầu lúc này.";
            default -> "Thông tin xuất bản không hợp lệ.";
        };
        return ResponseEntity.status(e.status()).cacheControl(CacheControl.noStore())
                .body(new PublicationDtos.Error(error, e.code(), message, List.of()));
    }

    @ExceptionHandler({ForbiddenException.class, AccessDeniedException.class})
    ResponseEntity<Map<String, String>> forbidden(RuntimeException e) {
        return ResponseEntity.status(403).body(Map.of("error", "forbidden"));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, HttpMediaTypeNotSupportedException.class,
            MethodArgumentTypeMismatchException.class})
    ResponseEntity<PublicationDtos.Error> invalid(Exception e) {
        return publication(PublicationException.invalid());
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<PublicationDtos.Error> failed(Exception e) {
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        log.error("Publication request failed type={} rootType={}", e.getClass().getSimpleName(),
                root.getClass().getSimpleName());
        return publication(new PublicationException(500, "internal_error"));
    }
}
