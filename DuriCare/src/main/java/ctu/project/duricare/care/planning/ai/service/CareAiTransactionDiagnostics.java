package ctu.project.duricare.care.planning.ai.service;

import java.sql.SQLException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.transaction.TransactionTimedOutException;

/** Bounded internal labels only; never log SQL, parameters, exception messages or provider text. */
final class CareAiTransactionDiagnostics {
    enum Phase { SNAPSHOT, MUTATION, FINAL_EVIDENCE_ADMISSION }
    enum Category { TIMEOUT_OR_CANCEL, CONCURRENCY, DATABASE, TRANSACTION }
    record Details(Category category, String sqlState) { }

    private static final Logger LOG = LoggerFactory.getLogger(CareAiTransactionDiagnostics.class);

    private CareAiTransactionDiagnostics() {
    }

    static Details classify(Throwable failure) {
        Throwable current = failure;
        boolean timeout = false;
        for (int depth = 0; current != null && depth < 16; depth++, current = current.getCause()) {
            timeout |= current instanceof QueryTimeoutException || current instanceof TransactionTimedOutException;
            if (current instanceof SQLException sql) {
                for (int next = 0; sql != null && next < 16; next++, sql = sql.getNextException()) {
                    String state = sql.getSQLState();
                    if (state != null && state.matches("[A-Z0-9]{5}")) {
                        Category category = state.equals("57014") ? Category.TIMEOUT_OR_CANCEL
                                : state.startsWith("40") || state.equals("55P03") ? Category.CONCURRENCY
                                : Category.DATABASE;
                        return new Details(category, state);
                    }
                }
            }
        }
        return new Details(timeout ? Category.TIMEOUT_OR_CANCEL : Category.TRANSACTION, "UNAVAILABLE");
    }

    static void record(Phase phase, Throwable failure) {
        var details = classify(failure);
        LOG.warn("Care AI transaction failed: phase={} category={} sqlState={}",
                phase, details.category(), details.sqlState());
    }
}
