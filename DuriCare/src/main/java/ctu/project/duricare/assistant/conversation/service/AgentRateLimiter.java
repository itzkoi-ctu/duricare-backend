package ctu.project.duricare.assistant.conversation.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Sliding one-minute window, shared by a user's conversations, local to this process.
 */
@Component
public class AgentRateLimiter {
    private final int limit;
    private final Clock clock;
    private final Map<Long, Deque<Instant>> windows = new HashMap<>();

    @Autowired
    public AgentRateLimiter(@Value("${agent.rate-limit-per-minute:10}") int limit) {
        this(limit, Clock.systemUTC());
    }

    AgentRateLimiter(int limit, Clock clock) {
        if (limit < 1) {
            throw new IllegalArgumentException("agent.rate-limit-per-minute must be positive");
        }
        this.limit = limit;
        this.clock = clock;
    }

    public synchronized void acquire(Long userId) {
        Instant now = clock.instant(), cutoff = now.minusSeconds(60);
        // Expire inactive users, so the in-memory map does not retain every user forever.
        windows.values().forEach(queue -> {
            while (!queue.isEmpty() && !queue.peekFirst().isAfter(cutoff)) {
                queue.removeFirst();
            }
        });
        windows.values().removeIf(Deque::isEmpty);
        var queue = windows.computeIfAbsent(userId, key -> new ArrayDeque<>());
        if (queue.size() >= limit) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Bạn đã gửi quá nhiều câu hỏi. Vui lòng thử lại sau một phút.");
        }
        queue.addLast(now);
    }
}
