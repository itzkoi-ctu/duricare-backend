package ctu.project.DuriCare.knowledge.governance;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Savepoint;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class PublicationCatalogContextTest {
    @Test
    void failedOwnedRollbackAbortsInsteadOfEnablingAutocommitOnDirtyConnection() throws Exception {
        var connection = mock(Connection.class);
        when(connection.getAutoCommit()).thenReturn(true);
        when(connection.prepareStatement(anyString())).thenReturn(mock(PreparedStatement.class));
        doThrow(new SQLException("TEST rollback failure", "08006")).when(connection).rollback();
        var jdbc = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
        assertThatThrownBy(() -> PublicationCatalogContext.read(jdbc, scoped -> "TEST catalog"))
                .isInstanceOf(DataAccessException.class).hasRootCauseMessage("TEST rollback failure");
        verify(connection).abort(any());
        verify(connection, never()).setAutoCommit(true);
    }

    @Test
    void failedCallerRollbackPreservesOriginalRejectionAndAbortsConnection() throws Exception {
        var connection = mock(Connection.class);
        var savepoint = mock(Savepoint.class);
        when(connection.getAutoCommit()).thenReturn(false);
        when(connection.setSavepoint()).thenReturn(savepoint);
        when(connection.prepareStatement(anyString())).thenReturn(mock(PreparedStatement.class));
        doThrow(new SQLException("TEST savepoint restore failure", "08006")).when(connection).rollback(savepoint);
        var jdbc = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
        var rejection = new PublicationException(503, "publication_schema_not_ready");
        assertThatThrownBy(() -> PublicationCatalogContext.read(jdbc, scoped -> { throw rejection; }))
                .isSameAs(rejection).satisfies(e -> assertThat(e.getSuppressed()).hasSize(1));
        verify(connection).abort(any());
        verify(connection, never()).commit();
        verify(connection, never()).setAutoCommit(anyBoolean());
    }
}
