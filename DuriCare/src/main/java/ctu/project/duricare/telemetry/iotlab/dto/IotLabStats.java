package ctu.project.duricare.telemetry.iotlab.dto;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Mutable only within a run; status receives an immutable snapshot.
 */
public class IotLabStats {
    private long fetched, inserted, duplicates, skippedUnit, skippedNonNumeric, skippedMalformed, skippedUnmapped,
            pages, errors;
    private long skippedResponse;
    private long fetchNanos, dbCheckNanos, dbInsertNanos;
    private final Map<String, IotLabStats> streams = new LinkedHashMap<>();

    public record StreamSnapshot(long fetched, long inserted, long duplicates, long skipped) {
    }

    public record Snapshot(long fetched, long inserted, long duplicates, long skippedUnit, long skippedNonNumeric,
            long skippedMalformed, long skippedUnmapped, long pages, long errors, long skippedResponse, long skipped,
            Map<String, StreamSnapshot> perStream, long fetchMs, long dbCheckMs, long dbInsertMs) {
    }

    public Snapshot snapshot() {
        var perStream = new LinkedHashMap<String, StreamSnapshot>();
        streams.forEach(
                (id, s) -> perStream.put(id, new StreamSnapshot(s.fetched, s.inserted, s.duplicates, s.skipped())));
        return new Snapshot(fetched, inserted, duplicates, skippedUnit, skippedNonNumeric, skippedMalformed,
                skippedUnmapped, pages, errors, skippedResponse, skipped(), Map.copyOf(perStream),
                fetchNanos / 1_000_000, dbCheckNanos / 1_000_000, dbInsertNanos / 1_000_000);
    }

    private long skipped() {
        return skippedUnit + skippedNonNumeric + skippedMalformed + skippedUnmapped + skippedResponse;
    }

    public IotLabStats stream(String id) {
        // Invalid source IDs share a bounded bucket; never echo untrusted response text in status/logs.
        String key = id != null && id.matches("[0-9]{1,18}") ? id : "unmapped";
        return streams.computeIfAbsent(key, ignored -> new IotLabStats());
    }

    public void add(Long streamId, IotLabStats other) {
        add(other);
        stream(streamId.toString()).add(other);
    }

    public void add(IotLabStats other) {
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

    public long fetched() {
        return fetched;
    }
    public void incrementFetched() {
        fetched++;
    }
    public void addFetched(long value) {
        fetched += value;
    }
    public long inserted() {
        return inserted;
    }
    public void incrementInserted() {
        inserted++;
    }
    public void addInserted(long value) {
        inserted += value;
    }
    public long duplicates() {
        return duplicates;
    }
    public void incrementDuplicates() {
        duplicates++;
    }
    public void addDuplicates(long value) {
        duplicates += value;
    }
    public long skippedUnit() {
        return skippedUnit;
    }
    public void incrementSkippedUnit() {
        skippedUnit++;
    }
    public void addSkippedUnit(long value) {
        skippedUnit += value;
    }
    public long skippedNonNumeric() {
        return skippedNonNumeric;
    }
    public void incrementSkippedNonNumeric() {
        skippedNonNumeric++;
    }
    public void addSkippedNonNumeric(long value) {
        skippedNonNumeric += value;
    }
    public long skippedMalformed() {
        return skippedMalformed;
    }
    public void incrementSkippedMalformed() {
        skippedMalformed++;
    }
    public void addSkippedMalformed(long value) {
        skippedMalformed += value;
    }
    public long skippedUnmapped() {
        return skippedUnmapped;
    }
    public void incrementSkippedUnmapped() {
        skippedUnmapped++;
    }
    public void addSkippedUnmapped(long value) {
        skippedUnmapped += value;
    }
    public long pages() {
        return pages;
    }
    public void incrementPages() {
        pages++;
    }
    public void addPages(long value) {
        pages += value;
    }
    public long errors() {
        return errors;
    }
    public void incrementErrors() {
        errors++;
    }
    public void addErrors(long value) {
        errors += value;
    }
    public long skippedResponse() {
        return skippedResponse;
    }
    public void incrementSkippedResponse() {
        skippedResponse++;
    }
    public void addSkippedResponse(long value) {
        skippedResponse += value;
    }
    public long fetchNanos() {
        return fetchNanos;
    }
    public void incrementFetchNanos() {
        fetchNanos++;
    }
    public void addFetchNanos(long value) {
        fetchNanos += value;
    }
    public long dbCheckNanos() {
        return dbCheckNanos;
    }
    public void incrementDbCheckNanos() {
        dbCheckNanos++;
    }
    public void addDbCheckNanos(long value) {
        dbCheckNanos += value;
    }
    public long dbInsertNanos() {
        return dbInsertNanos;
    }
    public void incrementDbInsertNanos() {
        dbInsertNanos++;
    }
    public void addDbInsertNanos(long value) {
        dbInsertNanos += value;
    }
}
