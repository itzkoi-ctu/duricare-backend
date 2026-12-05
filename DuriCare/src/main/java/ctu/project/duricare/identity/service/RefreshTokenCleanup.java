package ctu.project.duricare.identity.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import ctu.project.duricare.identity.repository.RefreshTokenRepository;

@Component
@Slf4j
public class RefreshTokenCleanup {
    private final RefreshTokenRepository tokens;
    private final long retentionDays;

    public RefreshTokenCleanup(RefreshTokenRepository tokens,
            @Value("${refresh-token-cleanup.retention-days:7}") long retentionDays) {
        if (retentionDays < 0) {
            throw new IllegalArgumentException("Refresh token retention cannot be negative");
        }
        this.tokens = tokens;
        this.retentionDays = retentionDays;
    }

    @Scheduled(fixedRateString = "${refresh-token-cleanup.interval-ms:86400000}", initialDelayString = "${refresh-token-cleanup.initial-delay-ms:60000}")
    @Transactional
    public void cleanup() {
        Instant cutoff = Instant.now().minus(retentionDays, ChronoUnit.DAYS);
        int removed = tokens.deleteRetainedRevokedTokens(cutoff);
        log.info("Refresh token cleanup deleted={} retentionDays={}", removed, retentionDays);
    }
}
