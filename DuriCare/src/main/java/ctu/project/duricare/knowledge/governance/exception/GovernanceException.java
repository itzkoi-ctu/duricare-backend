package ctu.project.duricare.knowledge.governance.exception;

import java.util.List;

import lombok.Getter;

import ctu.project.duricare.knowledge.governance.dto.GovernanceDtos;

@Getter
public class GovernanceException extends RuntimeException {
    private final int status;
    private final String code;
    private final List<GovernanceDtos.FieldError> fields;

    public GovernanceException(int status, String code) {
        this(status, code, List.of());
    }

    public GovernanceException(int status, String code, List<GovernanceDtos.FieldError> fields) {
        super(code);
        this.status = status;
        this.code = code;
        this.fields = fields;
    }

    public static GovernanceException missing() {
        return new GovernanceException(404, "not_found");
    }

    public static GovernanceException conflict(String code) {
        return new GovernanceException(409, code);
    }
}
