package ctu.project.duricare.telemetry.source.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class SourceIdentityException extends ResponseStatusException {
    public SourceIdentityException(HttpStatus status, String code) {
        super(status, code);
    }

    public static SourceIdentityException conflict(String code) {
        return new SourceIdentityException(HttpStatus.CONFLICT, code);
    }
}
