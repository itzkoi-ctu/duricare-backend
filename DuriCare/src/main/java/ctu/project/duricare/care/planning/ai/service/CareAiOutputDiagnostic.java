package ctu.project.duricare.care.planning.ai.service;

import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import ctu.project.duricare.care.planning.service.CareCommandCodec;

/** Internal, bounded metadata only. Never include provider text, arbitrary JSON keys or exception details. */
public record CareAiOutputDiagnostic(Reason reason, Field field, int taskIndex) {
    private static final Logger LOG = LoggerFactory.getLogger(CareAiOutputDiagnostic.class);

    public enum Reason {
        EMPTY_BODY, BODY_SIZE, INVALID_UTF8, JSON_SYNTAX, DEPTH_LIMIT, ARRAY_LIMIT,
        TEXT_LIMIT, TEXT_CHARACTERS, SCALAR_TYPE, OBJECT_FIELDS, FIELD_VALUE, ARRAY_SHAPE,
        SCHEMA_VERSION, DISPOSITION, TASK_ID, REQUESTED_KIND, EVIDENCE_EMPTY, EVIDENCE_UNKNOWN,
        NONNUMERIC_FIELDS, DATE_WINDOW, DOMAIN_VALIDATION,
        FERTILIZER_SOURCE_REQUIRED, FERTILIZER_ENVELOPE_MISMATCH, FERTILIZER_ENVELOPE_INVALID,
        FERTILIZER_INPUT_REQUIRED, FERTILIZER_EVENT_CONSTRAINT, FERTILIZER_EVENT_WINDOW,
        FERTILIZER_PRODUCT_LOOKUP, FERTILIZER_PRODUCT_DOSE, FERTILIZER_PRODUCT_MIXTURE,
        FERTILIZER_EVENT_NUTRIENTS, FERTILIZER_MINIMUM_SPACING, FERTILIZER_MAXIMUM_EVENTS,
        FERTILIZER_LEDGER_INCOMPLETE, FERTILIZER_CYCLE_BUDGET,
        PROVIDER_CHOICES, PROVIDER_FINISH, PROVIDER_MODEL, PROVIDER_MESSAGE,
        PROVIDER_CONTENT_SIZE, PROVIDER_RESPONSE_UNREADABLE
    }

    public enum Field {
        DOCUMENT, UNKNOWN_FIELD, SCHEMA_VERSION, DISPOSITION, SUMMARY, LIMITATIONS, MISSING_INPUTS, TASKS,
        TASK, LOCAL_ID, KIND, TITLE, SCHEDULED_DATE, ENVELOPE_ID, EVENT_CONSTRAINT_ID, PRODUCTS,
        PRODUCT_ID, GRAMS_PER_TREE, REASON, EVIDENCE_HANDLES, PRECONDITIONS,
        INPUT_FACTS, LEDGER, PROVIDER_ENVELOPE;

        static Field fromKey(String key) {
            return switch (key) {
                case "schemaVersion" -> SCHEMA_VERSION;
                case "disposition" -> DISPOSITION;
                case "summary" -> SUMMARY;
                case "limitations" -> LIMITATIONS;
                case "missingInputs" -> MISSING_INPUTS;
                case "tasks" -> TASKS;
                case "localId" -> LOCAL_ID;
                case "kind" -> KIND;
                case "title" -> TITLE;
                case "scheduledDate" -> SCHEDULED_DATE;
                case "envelopeId" -> ENVELOPE_ID;
                case "eventConstraintId" -> EVENT_CONSTRAINT_ID;
                case "products" -> PRODUCTS;
                case "productId" -> PRODUCT_ID;
                case "gramsPerTree" -> GRAMS_PER_TREE;
                case "reason" -> REASON;
                case "evidenceHandles" -> EVIDENCE_HANDLES;
                case "preconditions" -> PRECONDITIONS;
                default -> UNKNOWN_FIELD;
            };
        }
    }

    public CareAiOutputDiagnostic {
        Objects.requireNonNull(reason);
        Objects.requireNonNull(field);
        if (taskIndex < -1 || taskIndex >= 20) {
            throw new IllegalArgumentException("Invalid diagnostic task index");
        }
    }

    public static CareAiFailure invalid(Reason reason, Field field, int taskIndex) {
        return new CareAiFailure(400, "CCPA_INVALID_OUTPUT", new CareAiOutputDiagnostic(reason, field, taskIndex));
    }

    public static CareAiFailure preserve(int status, String code, Reason reason, Field field, int taskIndex) {
        return new CareAiFailure(status, code, new CareAiOutputDiagnostic(reason, field, taskIndex));
    }

    public void record(long actorId, UUID proposalId, long version, long epoch, String content) {
        int length = content == null ? -1 : content.getBytes(StandardCharsets.UTF_8).length;
        String digest = content == null ? "UNAVAILABLE" : CareCommandCodec.hash(content);
        LOG.warn("Care AI output rejected: actorId={} proposalId={} version={} epoch={} attemptKind=COMPLETION "
                + "reason={} field={} taskIndex={} contentBytes={} contentSha256={}",
                actorId, proposalId, version, epoch, reason, field, taskIndex, length, digest);
    }
}
