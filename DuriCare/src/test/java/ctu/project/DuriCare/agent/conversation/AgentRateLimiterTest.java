package ctu.project.DuriCare.agent.conversation;

import java.time.*;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;

class AgentRateLimiterTest {
    static class MutableClock extends Clock {
        Instant now = Instant.parse("2026-10-06T00:00:00Z");

        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        public Clock withZone(ZoneId zone) {
            return this;
        }

        public Instant instant() {
            return now;
        }
    }

    @Test
    void eleventhRequestIs429AndUserWindowsAreIndependentAndExpireAt60Seconds() {
        var clock = new MutableClock();
        var limiter = new AgentRateLimiter(10, clock);
        for (int i = 0; i < 10; i++) limiter.acquire(1L);
        assertThatThrownBy(() -> limiter.acquire(1L)).isInstanceOfSatisfying(org.springframework.web.server.ResponseStatusException.class,
                error -> {
                    assertThat(error.getStatusCode().value()).isEqualTo(429);
                    assertThat(error.getReason()).contains("Vui lòng");
                });
        limiter.acquire(2L);
        clock.now = clock.now.plusSeconds(60);
        limiter.acquire(1L);
    }

    @Test
    void simultaneousRequestsCannotExceedTheLimit() {
        var limiter = new AgentRateLimiter(10, Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));
        var successes = new java.util.concurrent.atomic.AtomicInteger();
        java.util.stream.IntStream.range(0, 100).parallel().forEach(i -> {
            try {
                limiter.acquire(1L);
                successes.incrementAndGet();
            } catch (org.springframework.web.server.ResponseStatusException ignored) {
            }
        });
        assertThat(successes.get()).isEqualTo(10);
    }
}
