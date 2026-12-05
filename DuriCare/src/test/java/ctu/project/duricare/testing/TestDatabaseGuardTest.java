package ctu.project.duricare.testing;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TestDatabaseGuardTest {
    @Test
    void devUrlGuardRejectsSameDatabaseEvenWithDifferentCredentials() {
        assertThatThrownBy(() -> TestDatabaseGuard.rejectDevUrl("jdbc:postgresql://localhost:5432/dev?user=test",
                "jdbc:postgresql://127.0.0.1/dev?password=secret")).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("TEST_DATABASE_IS_DEV").hasMessageNotContaining("secret");
    }

    @Test
    void separateDatabaseIsAllowed() {
        assertThatCode(() -> TestDatabaseGuard.rejectDevUrl("jdbc:postgresql://localhost/test",
                "jdbc:postgresql://localhost/dev")).doesNotThrowAnyException();
    }

    @Test
    void malformedUrlFailsClosedWithoutLeakingSecrets() {
        assertThatThrownBy(() -> TestDatabaseGuard.rejectDevUrl("invalid-secret", "jdbc:postgresql://localhost/dev"))
                .hasMessage("Invalid PostgreSQL datasource URL; details redacted");
    }
}
