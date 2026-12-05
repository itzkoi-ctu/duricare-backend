package ctu.project.duricare.telemetry.iotlab.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import lombok.Getter;
import lombok.Setter;

import ctu.project.duricare.telemetry.iotlab.dto.IotLabTimeWindow;

/**
 * Operational state only: the routing/mapping model is unchanged.
 */
@Entity
@Table(name = "iotlab_mapping_progress")
@Getter
@Setter
public class IotLabMappingProgress {
    @Id
    private Long mappingId;
    private int consecutiveFailures;
    private long emptyRuns;
    @Column(length = 512)
    private String failureSignature;
    private Instant blockedSince;
    private Instant restartFrom;
    private Long observedCadenceMillis;
    private Instant errorFrom;
    private Instant errorTo;
    private Instant errorMinResultTime;
    private Instant errorMaxResultTime;
    private Long errorCount;
    @Version
    private Long version;

    public record ErrorDetail(String startTime, String endTime, Instant minResultTime, Instant maxResultTime,
            Long count) {
    }

    public ErrorDetail detail() {
        return errorFrom == null
                ? null
                : new ErrorDetail(IotLabTimeWindow.format(errorFrom), IotLabTimeWindow.format(errorTo),
                        errorMinResultTime, errorMaxResultTime, errorCount);
    }

    public void clearFailure() {
        consecutiveFailures = 0;
        failureSignature = null;
        blockedSince = null;
        errorFrom = errorTo = errorMinResultTime = errorMaxResultTime = null;
        errorCount = null;
    }

    public void fail(String code, IotLabTimeWindow window, Instant min, Instant max, Long count, Instant now) {
        errorFrom = window.from();
        errorTo = window.to();
        errorMinResultTime = min;
        errorMaxResultTime = max;
        errorCount = count;
        String signature = code + ":" + window.from() + ":" + window.to();
        consecutiveFailures = signature.equals(failureSignature) ? consecutiveFailures + 1 : 1;
        failureSignature = signature;
        if (consecutiveFailures >= 3 && blockedSince == null) {
            blockedSince = now;
        }
    }

    public static IotLabMappingProgress fresh(Long mappingId) {
        var state = new IotLabMappingProgress();
        state.setMappingId(mappingId);
        return state;
    }
}
