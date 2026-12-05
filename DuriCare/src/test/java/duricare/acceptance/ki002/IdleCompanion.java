package duricare.acceptance.ki002;

/** Fixture exec carrier; no application context or network I/O. */
public final class IdleCompanion {
    public static void main(String[] args) throws Exception {
        FixtureSupport.guard();
        Thread.sleep(900_000L);
    }
}
