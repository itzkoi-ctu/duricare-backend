package ctu.project.duricare.identity.entity;

/** Test-only access to ORM callbacks; production visibility remains unchanged. */
public final class IdentityEntityTestAccess {
    private IdentityEntityTestAccess() {
    }
    public static void validateScope(User user) {
        user.validateScope();
    }
    public static void validateHash(RefreshToken token) {
        token.validateHash();
    }
}
