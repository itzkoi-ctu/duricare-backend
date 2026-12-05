package ctu.project.duricare.farm.setup.controller;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Type;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Set;

import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.farm.controller.FarmController;
import ctu.project.duricare.farm.dto.FarmRequest;
import ctu.project.duricare.farm.setup.exception.FarmSetupFailure;
import ctu.project.duricare.farm.setup.service.FarmSetupRules;
import ctu.project.duricare.identity.owner.controller.AdminOwnerController;

/** Validate original JSON types/strict UTF-8 before MVC coercion or any business SQL. */
@ControllerAdvice
public final class FarmSetupInputAdvice extends RequestBodyAdviceAdapter {
    private static final JsonMapper JSON = JsonMapper.builder().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();
    @Override
    public boolean supports(MethodParameter p, Type t, Class<? extends HttpMessageConverter<?>> c) {
        return p.getContainingClass() == FarmController.class || (p.getContainingClass() == AdminOwnerController.class
                && p.getMethod() != null && p.getMethod().getName().equals("create"));
    }
    @Override
    public HttpInputMessage beforeBodyRead(HttpInputMessage input, MethodParameter p, Type t,
            Class<? extends HttpMessageConverter<?>> c) throws IOException {
        boolean farm = p.getContainingClass() == FarmController.class;
        var operation = FarmSetupRules.operation(input.getHeaders().get("Idempotency-Key"));
        if (!farm && operation == null) {
            return input;
        } // retain legacy OWNER decoder/validation contract
        var contentType = input.getHeaders().getContentType();
        if (contentType != null && contentType.getCharset() != null
                && !StandardCharsets.UTF_8.equals(contentType.getCharset())) {
            throw FarmSetupFailure.invalid("$request", "INVALID_JSON_UNICODE");
        }
        byte[] raw = input.getBody().readAllBytes();
        validate(raw, farm, operation != null);
        return new HttpInputMessage() {
            @Override
            public InputStream getBody() {
                return new ByteArrayInputStream(raw);
            }
            @Override
            public HttpHeaders getHeaders() {
                return input.getHeaders();
            }
        };
    }
    static void validate(byte[] raw, boolean farm, boolean keyed) {
        JsonNode root;
        try {
            String text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(raw)).toString();
            root = JSON.readTree(text);
        } catch (RuntimeException | CharacterCodingException invalid) {
            throw FarmSetupFailure.invalid("$request", "INVALID_JSON_UNICODE");
        }
        if (root == null || !root.isObject()) {
            throw FarmSetupFailure.invalid("$request", "OBJECT_REQUIRED");
        }
        var allowed = farm
                ? Set.of("name", "location", "area", "latitude", "longitude")
                : Set.of("email", "initialPassword", "farmId");
        if (keyed) {
            for (String name : root.propertyNames()) {
                if (!allowed.contains(name)) {
                    throw FarmSetupFailure.invalid("$request", "UNKNOWN_PROPERTY");
                }
            }
        }
        if (!farm) {
            return;
        }
        String name = string(root, "name"), location = string(root, "location");
        FarmSetupRules.normalize(new FarmRequest(name, location, number(root, "area"), number(root, "latitude"),
                number(root, "longitude")));
    }
    private static String string(JsonNode root, String field) {
        var n = root.get(field);
        if (n == null || n.isNull()) {
            return null;
        }
        if (!n.isString()) {
            throw FarmSetupFailure.invalid(field, "STRING_REQUIRED");
        }
        return n.asString();
    }
    private static Double number(JsonNode root, String field) {
        var n = root.get(field);
        if (n == null || n.isNull()) {
            return null;
        }
        if (!n.isNumber()) {
            throw FarmSetupFailure.invalid(field, "NUMBER_REQUIRED");
        }
        return n.doubleValue();
    }
}
