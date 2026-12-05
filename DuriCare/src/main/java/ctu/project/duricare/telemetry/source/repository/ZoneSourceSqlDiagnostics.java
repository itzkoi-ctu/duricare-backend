package ctu.project.duricare.telemetry.source.repository;

import java.sql.SQLException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.turbo.TurboFilter;
import ch.qos.logback.core.spi.FilterReply;
import org.slf4j.LoggerFactory;
import org.slf4j.Marker;
import org.springframework.transaction.TransactionTimedOutException;

/** A receipted source command reports typed failures, never Hibernate SQL causes or bound values. */
public final class ZoneSourceSqlDiagnostics {
    private static final ThreadLocal<Integer> DEPTH = new ThreadLocal<>();
    private ZoneSourceSqlDiagnostics() {
    }

    public static Scope suppressSqlCauses() {
        if (LoggerFactory.getILoggerFactory() instanceof LoggerContext context) {
            synchronized (context) {
                if (context.getTurboFilterList().stream().noneMatch(SourceSqlFilter.class::isInstance)) {
                    var filter = new SourceSqlFilter();
                    filter.setContext(context);
                    filter.start();
                    context.addTurboFilter(filter);
                }
            }
        }
        Integer previous = DEPTH.get();
        DEPTH.set(previous == null ? 1 : previous + 1);
        return () -> {
            if (previous == null) {
                DEPTH.remove();
            } else {
                DEPTH.set(previous);
            }
        };
    }
    /** Only fixed categories leave this boundary: never messages, SQL, parameters or a Throwable. */
    public static void reportStoreFailure(Throwable failure) {
        String category = "STORE_UNAVAILABLE", state = "NONE";
        var seen = Collections.newSetFromMap(new IdentityHashMap<Throwable, Boolean>());
        for (Throwable cause = failure; cause != null && seen.size() < 16
                && seen.add(cause); cause = cause.getCause()) {
            if (cause instanceof TransactionTimedOutException) {
                category = "TRANSACTION_TIMEOUT";
            }
            if (cause instanceof SQLException sql) {
                String raw = sql.getSQLState();
                state = Set
                        .of("23505", "23503", "23514", "23502", "42P01", "42703", "42883", "3F000", "42501", "55P03",
                                "57014", "40P01", "40001", "08000", "08001", "08003", "08006", "08007", "08P01")
                        .contains(raw == null ? "" : raw) ? raw : "OTHER";
                category = switch (state) {
                    case "23505" -> "IDENTITY_CONFLICT";
                    case "23503", "23514", "23502" -> "INTEGRITY_CONFLICT";
                    case "42P01", "42703", "42883", "3F000", "42501" -> "SCHEMA_OR_PRIVILEGE";
                    case "55P03" -> "LOCK_NOT_AVAILABLE";
                    case "57014" -> "STATEMENT_CANCELLED";
                    case "40P01" -> "DEADLOCK";
                    case "40001" -> "SERIALIZATION_FAILURE";
                    case "08000", "08001", "08003", "08006", "08007", "08P01" -> "CONNECTION_FAILURE";
                    default -> category;
                };
                break;
            }
        }
        LoggerFactory.getLogger(ZoneSourceSqlDiagnostics.class)
                .warn("ZONE_SOURCE_STORE_FAILURE category={} sqlState={}", category, state);
    }
    public interface Scope extends AutoCloseable {
        @Override
        void close();
    }
    private static final class SourceSqlFilter extends TurboFilter {
        @Override
        public FilterReply decide(Marker marker, Logger logger, Level level, String format, Object[] arguments,
                Throwable failure) {
            String name = logger.getName();
            Integer depth = DEPTH.get();
            return depth != null && depth > 0
                    && (name.equals("org.hibernate.orm.jdbc.error")
                            || name.equals("org.hibernate.engine.jdbc.spi.SqlExceptionHelper"))
                                    ? FilterReply.DENY
                                    : FilterReply.NEUTRAL;
        }
    }
}
