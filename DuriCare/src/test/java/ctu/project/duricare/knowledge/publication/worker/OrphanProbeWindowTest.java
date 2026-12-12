package ctu.project.duricare.knowledge.publication.worker;

import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

import ctu.project.duricare.knowledge.publication.dto.PublicationWork.OrphanNamespace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrphanProbeWindowTest {
    private OrphanNamespace hint(long value) {
        return new OrphanNamespace(new UUID(0, value), new UUID(1, value), new UUID(2, value));
    }

    @Test
    void expiresAtOneHourWithoutExtendingFromRepeatedReads() {
        var time = new AtomicLong();
        var window = new OrphanProbeWindow(time::get);
        var hint = hint(1);
        window.attempted(hint);
        time.set(TimeUnit.HOURS.toNanos(1) - 1);
        assertThat(window.recent()).containsExactly(hint.runId());
        time.incrementAndGet();
        assertThat(window.recent()).isEmpty();
    }

    @Test
    void fullWindowStopsNewProbesUntilEntriesExpireRatherThanEvictingEvidence() {
        var time = new AtomicLong();
        var window = new OrphanProbeWindow(time::get);
        for (int i = 1; i <= 4096; i++) {
            window.attempted(hint(i));
        }
        assertThat(window.remaining()).isZero();
        assertThatThrownBy(() -> window.attempted(hint(4097))).isInstanceOf(IllegalStateException.class);
        time.set(TimeUnit.HOURS.toNanos(1));
        assertThat(window.recent()).isEmpty();
        assertThat(window.remaining()).isEqualTo(4096);
    }

    @Test
    void restartAndCursorRewindCannotFabricateProviderSuccess() {
        var window = new OrphanProbeWindow(() -> 0L);
        var hint = hint(1);
        window.attempted(hint);
        assertThat(window.cursor()).isEqualTo(hint.publicationId());
        window.rewind();
        assertThat(window.cursor()).isNull();
        assertThat(window.recent()).containsExactly(hint.runId());
        assertThat(new OrphanProbeWindow(() -> 0L).recent()).isEmpty();
    }
}
