package ctu.project.DuriCare.knowledge.governance;

import java.util.List;

import lombok.Getter;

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

    static GovernanceException missing() {
        return new GovernanceException(404, "not_found");
    }

    static GovernanceException conflict(String code) {
        return new GovernanceException(409, code);
    }
}
