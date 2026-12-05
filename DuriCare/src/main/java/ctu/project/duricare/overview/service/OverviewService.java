package ctu.project.duricare.overview.service;

import jakarta.persistence.EntityManagerFactory;

import lombok.RequiredArgsConstructor;
import org.hibernate.engine.spi.SessionImplementor;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import ctu.project.duricare.overview.dto.OverviewResponse;
import ctu.project.duricare.overview.repository.OverviewDatabaseReader;
import ctu.project.duricare.weather.service.WeatherService;

/** Read/assemble first, release its transaction, then perform optional network I/O. */
@Service
@RequiredArgsConstructor
public class OverviewService {
    private final OverviewDatabaseReader database;
    private final WeatherService weather;
    private final EntityManagerFactory entityManagerFactory;

    @Transactional(propagation = Propagation.NEVER)
    public OverviewResponse getOverview(Long farmId, Integer trendHours) {
        // Also protect direct Java calls: suspending an outer transaction would retain its connection.
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalTransactionStateException("Overview cannot run inside an existing transaction");
        }
        // OSIV's inactive request session may use HOLD-until-close connection handling.
        // Leave an unused session aside so the reader owns and closes its own session.
        // An already connected caller session is rejected, never suspended across weather.
        Object requestSession = TransactionSynchronizationManager.getResource(entityManagerFactory);
        if (requestSession != null) {
            if (!(requestSession instanceof EntityManagerHolder holder) || holder.isSynchronizedWithTransaction()
                    || holder.getEntityManager().unwrap(SessionImplementor.class).getJdbcCoordinator()
                            .getLogicalConnection().isPhysicallyConnected()) {
                throw new IllegalTransactionStateException("Overview requires an unused request EntityManager");
            }
            TransactionSynchronizationManager.unbindResource(entityManagerFactory);
        }
        OverviewDatabaseReader.Snapshot snapshot;
        try {
            snapshot = database.read(farmId, trendHours);
        } finally {
            if (requestSession != null) {
                TransactionSynchronizationManager.bindResource(entityManagerFactory, requestSession);
            }
        }
        var data = snapshot.overview();
        var forecast = weather.getForLocation(snapshot.location());
        return new OverviewResponse(data.farmName(), data.generatedAt(), data.totalUnresolvedAlerts(), forecast,
                data.zones(), data.latestInsight());
    }

    public void setStaleAfterMinutes(long minutes) {
        database.setStaleAfterMinutes(minutes);
    }
}
