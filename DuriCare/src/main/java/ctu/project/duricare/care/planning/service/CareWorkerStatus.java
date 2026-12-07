package ctu.project.duricare.care.planning.service;

import java.time.Instant;
import java.util.ArrayDeque;

import tools.jackson.databind.JsonNode;

/** Small bounded lifecycle history, no private targets, provider bodies or unbounded telemetry. */
public final class CareWorkerStatus {
    private final ArrayDeque<JsonNode> recent = new ArrayDeque<>();
    private String state = "NOT_RUN";
    private Instant lastRun;

    public synchronized void record(String next, Instant at) {
        state = next;
        lastRun = at;
        recent.addFirst(CarePlanDocuments.object().put("state", next).put("at", at.toString()));
        while (recent.size() > 8) {
            recent.removeLast();
        }
    }

    public synchronized JsonNode view() {
        var result = CarePlanDocuments.object().put("state", state);
        if (lastRun == null) {
            result.putNull("lastRun");
        } else {
            result.put("lastRun", lastRun.toString());
        }
        var history = CareCommandCodec.JSON.createArrayNode();
        recent.forEach(item -> history.add(item.deepCopy()));
        return result.set("recent", history);
    }
}
