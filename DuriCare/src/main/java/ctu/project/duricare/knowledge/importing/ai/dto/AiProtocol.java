package ctu.project.duricare.knowledge.importing.ai.dto;

import java.util.UUID;

import tools.jackson.databind.JsonNode;

import ctu.project.duricare.knowledge.importing.ai.exception.AiFailure;
import ctu.project.duricare.knowledge.importing.ai.service.AiCanonical;

public final class AiProtocol {
    private AiProtocol() {
    }
    public record Create(String contractVersion, UUID operationId, long importVersion, String extractionIdentityHash,
            String blockMapHash, AiBlocks.Selection selection, String selectionHash, String promptVersion,
            String outputSchemaVersion, String budgetPolicyVersion, String scopeConsentVersion,
            boolean externalProcessingConfirmed) {
    }
    public record Cancel(UUID cancelOperationId, long expectedJobVersion) {
    }
    public static Create create(byte[] bytes) {
        JsonNode n = AiCanonical.parse(bytes, 16384);
        AiCanonical.fields(n, "contractVersion", "operationId", "importVersion", "extractionIdentityHash",
                "blockMapHash", "selection", "selectionHash", "promptVersion", "outputSchemaVersion",
                "budgetPolicyVersion", "scopeConsentVersion", "externalProcessingConfirmed");
        fixed(n, "contractVersion", "KIA-1");
        fixed(n, "promptVersion", "KIA-PROMPT-1");
        fixed(n, "outputSchemaVersion", "KIA-OUTPUT-1");
        fixed(n, "budgetPolicyVersion", "KIA-BUDGET-1");
        fixed(n, "scopeConsentVersion", "KIA-CONSENT-1");
        if (!n.get("externalProcessingConfirmed").isBoolean() || !n.get("externalProcessingConfirmed").asBoolean()) {
            throw new AiFailure(400, "consent_required");
        }
        JsonNode s = n.get("selection");
        AiCanonical.fields(s, "firstBlockId", "lastBlockId");
        return new Create("KIA-1", uuid(text(n, "operationId")), number(n, "importVersion"),
                hash(n, "extractionIdentityHash"), hash(n, "blockMapHash"),
                new AiBlocks.Selection(text(s, "firstBlockId"), text(s, "lastBlockId")), hash(n, "selectionHash"),
                "KIA-PROMPT-1", "KIA-OUTPUT-1", "KIA-BUDGET-1", "KIA-CONSENT-1", true);
    }
    public static Cancel cancel(byte[] bytes) {
        var n = AiCanonical.parse(bytes, 1024);
        AiCanonical.fields(n, "cancelOperationId", "expectedJobVersion");
        return new Cancel(uuid(text(n, "cancelOperationId")), number(n, "expectedJobVersion"));
    }
    public static void fixed(JsonNode n, String key, String value) {
        if (!value.equals(text(n, key))) {
            throw new AiFailure(400, "invalid_request");
        }
    }
    static String hash(JsonNode n, String key) {
        String s = text(n, key);
        if (!s.matches("[0-9a-f]{64}")) {
            throw new AiFailure(400, "invalid_request");
        }
        return s;
    }
    public static String text(JsonNode n, String key) {
        var v = n.get(key);
        if (v == null || !v.isString()) {
            throw new AiFailure(400, "invalid_request");
        }
        return v.asString();
    }
    public static long number(JsonNode n, String key) {
        var v = n.get(key);
        if (v == null || !v.isIntegralNumber() || v.longValue() < 0) {
            throw new AiFailure(400, "invalid_request");
        }
        return v.longValue();
    }
    public static UUID uuid(String s) {
        if (s == null || !s.matches("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")) {
            throw new AiFailure(400, "invalid_request");
        }
        return UUID.fromString(s);
    }
}
