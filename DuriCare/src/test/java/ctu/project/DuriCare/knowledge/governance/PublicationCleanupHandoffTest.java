package ctu.project.DuriCare.knowledge.governance;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import java.time.Instant;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Defense-in-depth cases which are not all constructible through normal worker transitions. */
class PublicationCleanupHandoffTest {
    @ParameterizedTest
    @ValueSource(strings = {"RUNNING", "WAITING_GATE", "INDEX", "LEASE_OWNER", "LEASE_UNTIL", "CURRENT_RUN"})
    void unexpectedOrLeasedWorkRefusesBeforeAnyMutation(String scenario) {
        var jdbc = mock(JdbcTemplate.class);
        var repo = new PublicationRepository(jdbc, "test_revoke_cleanup");
        UUID publication = UUID.randomUUID();
        var row = new HashMap<String, Object>();
        row.put("id", UUID.randomUUID());
        row.put("kind", scenario.equals("INDEX") ? "INDEX" : "CLEANUP");
        row.put("status", Set.of("RUNNING", "WAITING_GATE").contains(scenario) ? scenario : "QUEUED");
        if (scenario.equals("LEASE_OWNER")) row.put("lease_owner", UUID.randomUUID());
        if (scenario.equals("LEASE_UNTIL")) row.put("lease_until", java.sql.Timestamp.from(Instant.now()));
        if (scenario.equals("CURRENT_RUN")) row.put("current_run_id", UUID.randomUUID());
        when(jdbc.queryForList(anyString(), eq(publication))).thenReturn(List.of(row));
        var error = catchThrowable(() -> repo.handoffPendingCleanup(publication, Instant.parse("2026-12-02T00:00:00Z")));
        assertThat(error).isInstanceOf(PublicationException.class);
        assertThat(((PublicationException) error).status()).isEqualTo(409);
        assertThat(((PublicationException) error).code()).isEqualTo("live_job_exists");
        verify(jdbc).queryForList(anyString(), eq(publication));
        verifyNoMoreInteractions(jdbc);
    }
}
