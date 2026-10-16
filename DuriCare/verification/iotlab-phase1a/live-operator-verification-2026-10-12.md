# IoT Lab live verification reported by operator — 2026-10-12

Evidence supplied by the user from their running backend/Postman and database SQL in this chat. These responses were not independently fetched by the coding agent. They supplement the earlier mock-backed integration tests; no additional live requests or writes were made to produce this document.

## Mapping and remote metadata

- Mapping ID 1: stream 104, station 22, local Zone 9, TEMPERATURE.
- Remote expected sensor ID 1, expected unit °C, enabled true.
- Live validation response supplied by operator: MATCH, actualSensorId 1.

## Database evidence

The operator supplied two SQL excerpts, each containing 20 persisted IOTLAB readings for Zone 9 / TEMPERATURE. The first excerpt contains September 28 observations; the later excerpt reaches October 12. These excerpts do not establish the total row count.

Latest row in the supplied later excerpt:

```json
{
  "id": 5300,
  "zone_id": 9,
  "type": "TEMPERATURE",
  "value": 28.1,
  "record_at": "2026-10-12 02:47:20.058+00",
  "source": "IOTLAB",
  "external_id": "6acc4a38e81c9b7d66cf543f"
}
```

The mapping's final lastResultTime equals this timestamp. Comparison against a separately captured raw remote observation payload remains outstanding.

## Repeated synchronization

Final status supplied after the operator repeated synchronization:

| Field | Value |
|---|---|
| enabled / running | true / false |
| startedAt | 2026-10-12T03:03:52.995667500Z |
| completedAt | 2026-10-12T03:06:47.875527200Z |
| outcome | COMPLETED |
| fetched | 1686 |
| inserted | 0 |
| duplicates | 1686 |
| pages | 19 |
| errors | 0 |
| skippedUnit / skippedNonNumeric / skippedMalformed / skippedUnmapped | all 0 |
| insertedPerStream | 104: 0 |
| lastObservedUnit | °C |
| lastResultTime | 2026-10-12T02:47:20.058Z |
| lastSuccessAt | 2026-10-12T03:06:47.691625Z |
| lastError | null |
| pendingFrom / pendingTo / pendingEnd | all null |

Local Vietnam times: 10:03:52.995 to 10:06:47.876, approximately 2 minutes 55 seconds. This demonstrates a completed repeated read of 1686 observations with no new inserts and no recorded processing errors. The earlier BUSY/409 response was consistent with an active synchronization holding the execution lock; a BUSY response is not its progress report.

## Interpretation and remaining checks

- Operator evidence supports successful live metadata access, mapping to local sensor storage, paginated synchronization, completion/checkpoint handling, and duplicate suppression for the repeated range.
- Identical values at nearby timestamps with different external IDs are distinct observations, not automatically duplicates.
- The earlier 3-day sync returned an empty response, but the later 30-day sync persisted observations inside that same recent period. The reason for the earlier empty response has not been established; it cannot be attributed solely to all available data being old.
- Scheduled execution has not yet been separately demonstrated by a captured later automatic run.
- The live SAVE-ONLY side effects, other streams, sensor calibration and agricultural suitability have not been established by these responses. Earlier automated tests cover the implemented SAVE-ONLY boundaries.
- No claim is made that the SQL excerpts alone prove completeness of the remote history or timestamp/value equality with an independently captured raw payload.
- No code or database changes, test fixtures, or Git commits were introduced by documenting these results.
