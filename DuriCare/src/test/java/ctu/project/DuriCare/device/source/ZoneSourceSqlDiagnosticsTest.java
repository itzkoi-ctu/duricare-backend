package ctu.project.DuriCare.device.source;

import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.concurrent.Executors;
import static org.assertj.core.api.Assertions.*;

class ZoneSourceSqlDiagnosticsTest {
    @Test void suppressesOnlyScopedSqlDiagnosticsAndRestoresNestedThreadContext()throws Exception {
        Logger sql=(Logger)LoggerFactory.getLogger("org.hibernate.orm.jdbc.error");Logger other=(Logger)LoggerFactory.getLogger("ctu.project.DuriCare.TEST-safe-diagnostic");
        var a=new ListAppender<ILoggingEvent>();var b=new ListAppender<ILoggingEvent>();a.start();b.start();sql.addAppender(a);other.addAppender(b);var pool=Executors.newSingleThreadExecutor();
        try {
            try(var outer=ZoneSourceSqlDiagnostics.suppressSqlCauses()) {
                sql.error("TEST_PRIVATE_SQL_CAUSE");
                try(var inner=ZoneSourceSqlDiagnostics.suppressSqlCauses()){sql.error("TEST_PRIVATE_NESTED_SQL");}
                sql.error("TEST_PRIVATE_AFTER_NESTED");other.error("TEST_TYPED_SAFE_CODE");
                pool.submit(()->sql.error("TEST_OTHER_THREAD_SQL_DIAGNOSTIC")).get();
            }
            sql.error("TEST_OUTSIDE_SOURCE_COMMAND");
            assertThat(a.list.stream().map(ILoggingEvent::getFormattedMessage)).containsExactly("TEST_OTHER_THREAD_SQL_DIAGNOSTIC","TEST_OUTSIDE_SOURCE_COMMAND");
            assertThat(b.list.stream().map(ILoggingEvent::getFormattedMessage)).containsExactly("TEST_TYPED_SAFE_CODE");
        } finally {sql.detachAppender(a);other.detachAppender(b);pool.shutdownNow();}
    }
}
