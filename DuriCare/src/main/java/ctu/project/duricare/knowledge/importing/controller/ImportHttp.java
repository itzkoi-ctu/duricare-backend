package ctu.project.duricare.knowledge.importing.controller;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.access.AccessDeniedException;

import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.knowledge.governance.exception.GovernanceException;
import ctu.project.duricare.knowledge.importing.dto.ImportDtos;
import ctu.project.duricare.knowledge.importing.exception.ImportFailure;
import ctu.project.duricare.knowledge.importing.service.ImportJson;

/** Response policy confined to the seven new routes. */
public final class ImportHttp {
    private ImportHttp() {
    }
    public static boolean route(HttpServletRequest r) {
        String path = r.getRequestURI().substring(r.getContextPath().length());
        return path.equals("/api/knowledge/imports") || path.startsWith("/api/knowledge/imports/")
                || path.matches("/api/knowledge/revisions/[^/]+/import-provenance");
    }
    public static UUID uuid(String value) {
        if (value == null || !value.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")) {
            throw new ImportFailure(400, "invalid_request");
        }
        return UUID.fromString(value);
    }
    public static int status(Throwable e) {
        return e instanceof ForbiddenException || e instanceof AccessDeniedException
                ? 403
                : e instanceof GovernanceException g ? g.getStatus() : e instanceof ImportFailure f ? f.status() : 500;
    }
    public static Object body(Throwable e) {
        if (status(e) == 403) {
            return new ImportDtos.AuthError("forbidden");
        }
        String code = e instanceof ImportFailure f
                ? f.code()
                : e instanceof GovernanceException g ? g.getCode() : "internal_error";
        if (e instanceof GovernanceException && status(e) == 404) {
            code = "revision_not_found";
        }
        if (e instanceof GovernanceException && status(e) == 503) {
            code = "import_schema_not_ready";
        }
        var fields = e instanceof ImportFailure f
                ? f.fields().stream().map(v -> new ImportDtos.FieldError(v.field(), v.code(), v.message())).toList()
                : e instanceof GovernanceException g
                        ? g.getFields().stream().map(v -> new ImportDtos.FieldError(v.field(), v.code(), v.message()))
                                .toList()
                        : List.<ImportDtos.FieldError>of();
        String error = switch (status(e)) {
            case 400 -> "bad_request";
            case 404 -> "not_found";
            case 409 -> "conflict";
            case 410 -> "gone";
            case 413 -> "payload_too_large";
            case 415 -> "unsupported_media_type";
            case 422 -> "unprocessable_entity";
            case 429 -> "too_many_requests";
            case 503 -> "service_unavailable";
            default -> "internal_error";
        };
        return new ImportDtos.Error(error, code,
                "Không thể thực hiện thao tác nhập tài liệu. Vui lòng kiểm tra yêu cầu.", fields);
    }
    public static void error(HttpServletResponse response, Throwable e) throws IOException {
        response.setStatus(status(e));
        response.setHeader("Cache-Control", "no-store");
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        if (status(e) == 429) {
            response.setHeader("Retry-After", "5");
        }
        response.getOutputStream().write(ImportJson.bytes(body(e)));
    }
}
