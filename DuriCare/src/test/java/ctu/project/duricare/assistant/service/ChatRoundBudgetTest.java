package ctu.project.duricare.assistant.service;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ChatRoundBudgetTest {
    @Test
    void parallelReservationsNeverAdmitMoreThanEightDispatches() {
        var budget = new ChatRoundBudget();
        var admitted = new AtomicInteger();
        IntStream.range(0, 32).parallel().forEach(i -> {
            try {
                budget.beforeModel();
                admitted.incrementAndGet();
            } catch (ChatRoundBudget.Exhausted expected) {
            }
        });
        assertThat(admitted.get()).isEqualTo(8);
        assertThatThrownBy(budget::beforeModel).isInstanceOf(ChatRoundBudget.Exhausted.class);
    }

    @Test
    void independentRequestHasItsOwnBudget() {
        var first = new ChatRoundBudget();
        for (int i = 0; i < 8; i++) {
            first.beforeModel();
        }
        assertThatThrownBy(first::beforeModel).isInstanceOf(ChatRoundBudget.Exhausted.class);
        assertThatCode(new ChatRoundBudget()::beforeModel).doesNotThrowAnyException();
    }
}
