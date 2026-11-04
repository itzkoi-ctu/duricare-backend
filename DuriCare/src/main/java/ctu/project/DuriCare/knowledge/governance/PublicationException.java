package ctu.project.DuriCare.knowledge.governance;

public class PublicationException extends RuntimeException {
    private final int status;
    private final String code;

    public PublicationException(int status, String code) {
        super(code);
        this.status = status;
        this.code = code;
    }

    public int status() {
        return status;
    }

    public String code() {
        return code;
    }

    static PublicationException invalid() {
        return new PublicationException(400, "invalid_request");
    }

    static PublicationException missing() {
        return new PublicationException(404, "not_found");
    }

    static PublicationException conflict(String code) {
        return new PublicationException(409, code);
    }
}
