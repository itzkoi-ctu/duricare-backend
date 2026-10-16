package ctu.project.DuriCare.auth;

/**
 * Expected authentication failures; never include supplied credentials or cookie values.
 */
public class AuthFailure extends RuntimeException {
    public AuthFailure(String message) {
        super(message);
    }
}
