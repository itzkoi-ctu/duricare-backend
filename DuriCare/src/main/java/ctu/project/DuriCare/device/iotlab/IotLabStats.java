package ctu.project.DuriCare.device.iotlab;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Mutable only within a run; status receives an immutable snapshot.
 */
public class IotLabStats {
    long fetched, inserted, duplicates, skippedUnit, skippedNonNumeric, skippedMalformed, skippedUnmapped, pages, errors;
    long skippedResponse;
    long fetchNanos, dbCheckNanos, dbInsertNanos;
    private final Map<String, IotLabStats> streams = new LinkedHashMap<>();

    public record StreamSnapshot(long fetched, long inserted, long duplicates, long skipped) {
    }

    public record Snapshot(long fetched, long inserted, long duplicates, long skippedUnit,
                           long skippedNonNumeric, long skippedMalformed, long skippedUnmapped, long pages,
                           long errors, long skippedResponse, long skipped, Map<String, StreamSnapshot> perStream,
                           long fetchMs, long dbCheckMs, long dbInsertMs) {
    }

    public Snapshot snapshot() {
        var perStream = new LinkedHashMap<String, StreamSnapshot>();
        streams.forEach((id, s) -> perStream.put(id, new StreamSnapshot(s.fetched, s.inserted, s.duplicates, s.skipped())));
        return new Snapshot(fetched, inserted, duplicates, skippedUnit,
                skippedNonNumeric, skippedMalformed, skippedUnmapped, pages, errors, skippedResponse, skipped(), Map.copyOf(perStream),
                fetchNanos / 1_000_000, dbCheckNanos / 1_000_000, dbInsertNanos / 1_000_000);
    }

    long skipped() {
        return skippedUnit + skippedNonNumeric + skippedMalformed + skippedUnmapped + skippedResponse;
    }

    IotLabStats stream(String id) {
        // Invalid source IDs share a bounded bucket; never echo untrusted response text in status/logs.
        String key = id != null && id.matches("[0-9]{1,18}") ? id : "unmapped";
        return streams.computeIfAbsent(key, ignored -> new IotLabStats());
    }

    void add(Long streamId, IotLabStats other) {
        add(other);
        stream(streamId.toString()).add(other);
    }

    void add(IotLabStats other) {
        inserted += other.inserted;
        duplicates += other.duplicates;
        skippedUnit += other.skippedUnit;
        skippedNonNumeric += other.skippedNonNumeric;
        skippedMalformed += other.skippedMalformed;
        skippedUnmapped += other.skippedUnmapped;
        errors += other.errors;
        skippedResponse += other.skippedResponse;
        fetchNanos += other.fetchNanos;
        dbCheckNanos += other.dbCheckNanos;
        dbInsertNanos += other.dbInsertNanos;
    }
}
