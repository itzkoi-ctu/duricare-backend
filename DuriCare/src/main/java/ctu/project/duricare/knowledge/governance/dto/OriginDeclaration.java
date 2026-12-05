package ctu.project.duricare.knowledge.governance.dto;

import java.text.Normalizer;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import tools.jackson.databind.JsonNode;

import ctu.project.duricare.knowledge.governance.exception.GovernanceException;
import ctu.project.duricare.knowledge.publication.service.PublicationCanonical;
import ctu.project.duricare.knowledge.publication.service.PublicationJson;

/** Original attribution. Private declaration fields never enter a KnowledgeHit. */
public record OriginDeclaration(OriginClass originClass, AuthorState authorState, String publicAuthorName,
        Boolean declarationConfirmed, Boolean displayAuthorized, String authorshipEvidence,
        String displayAuthorizationEvidence, Long originalExpertUserId) {
    public enum OriginClass {
        EXPERT_AUTHORED, EXTERNAL_REFERENCE, UNDETERMINED
    }
    public enum AuthorState {
        NAMED, UNKNOWN, WITHHELD
    }
    private static final Set<String> KEYS = Set.of("originClass", "authorState", "publicAuthorName",
            "declarationConfirmed", "displayAuthorized", "authorshipEvidence", "displayAuthorizationEvidence",
            "originalExpertUserId");

    public static OriginDeclaration parse(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isObject()) {
            throw invalid("origin");
        }
        try {
            var values = PublicationJson.convertValue(node, Map.class);
            if (!KEYS.containsAll(values.keySet())) {
                throw invalid("origin");
            }
            for (String field : List.of("publicAuthorName", "authorshipEvidence", "displayAuthorizationEvidence",
                    "originClass", "authorState")) {
                if (node.hasNonNull(field) && !node.get(field).isString()) {
                    throw invalid("origin." + field);
                }
            }
            for (String field : List.of("declarationConfirmed", "displayAuthorized")) {
                if (node.hasNonNull(field) && !node.get(field).isBoolean()) {
                    throw invalid("origin." + field);
                }
            }
            if (node.hasNonNull("originalExpertUserId") && (!node.get("originalExpertUserId").isIntegralNumber()
                    || !node.get("originalExpertUserId").canConvertToLong())) {
                throw invalid("origin.originalExpertUserId");
            }
            var raw = PublicationJson.treeToValue(node, OriginDeclaration.class);
            var result = new OriginDeclaration(raw.originClass(), raw.authorState(),
                    text(raw.publicAuthorName(), 300, "publicAuthorName"), raw.declarationConfirmed(),
                    raw.displayAuthorized(), text(raw.authorshipEvidence(), 2000, "authorshipEvidence"),
                    text(raw.displayAuthorizationEvidence(), 2000, "displayAuthorizationEvidence"),
                    raw.originalExpertUserId());
            if (result.publicAuthorName() != null
                    && result.publicAuthorName().codePoints().anyMatch(Character::isISOControl)) {
                throw invalid("origin.publicAuthorName");
            }
            if (result.originalExpertUserId() != null && result.originalExpertUserId() < 1) {
                throw invalid("origin.originalExpertUserId");
            }
            if (result.authorState() != null && result.authorState() != AuthorState.NAMED
                    && (result.publicAuthorName() != null || Boolean.TRUE.equals(result.displayAuthorized()))) {
                throw invalid("origin.authorState");
            }
            return result;
        } catch (GovernanceException failure) {
            throw failure;
        } catch (RuntimeException failure) {
            throw invalid("origin");
        }
    }

    private static String text(String value, int max, String field) {
        if (value == null) {
            return null;
        }
        String normalized = Normalizer.normalize(value.strip(), Normalizer.Form.NFC);
        if (normalized.length() > max) {
            throw invalid("origin." + field);
        }
        // The canonical codec also rejects invalid surrogate pairs.
        PublicationCanonical.encode(normalized);
        return normalized.isEmpty() ? null : normalized;
    }

    public Map<String, Object> publicProjection() {
        var result = new LinkedHashMap<String, Object>();
        result.put("originClass", originClass == null ? "UNDETERMINED" : originClass.name());
        result.put("authorState", authorState == null ? "UNKNOWN" : authorState.name());
        result.put("publicAuthorName", authorState == AuthorState.NAMED ? publicAuthorName : null);
        return Collections.unmodifiableMap(result);
    }

    public String originHash() {
        if (originClass == null || authorState == null
                || authorState == AuthorState.NAMED && publicAuthorName == null) {
            return null;
        }
        return PublicationCanonical.hash(PublicationCanonical.encode(publicProjection()));
    }

    public void requireSubmission() {
        if (originClass == null || originClass == OriginClass.UNDETERMINED || authorState == null
                || !Boolean.TRUE.equals(declarationConfirmed) || authorshipEvidence == null) {
            throw invalid("origin");
        }
        if (authorState == AuthorState.NAMED && (publicAuthorName == null || !Boolean.TRUE.equals(displayAuthorized)
                || displayAuthorizationEvidence == null)) {
            throw invalid("origin.publicAuthorName");
        }
        if (authorState != AuthorState.NAMED && !Boolean.FALSE.equals(displayAuthorized)) {
            throw invalid("origin.displayAuthorized");
        }
    }

    public OriginDeclaration copiedProposal() {
        return new OriginDeclaration(originClass, authorState, publicAuthorName, false, displayAuthorized,
                authorshipEvidence, displayAuthorizationEvidence, originalExpertUserId);
    }

    public static GovernanceException invalid(String field) {
        return new GovernanceException(400, "validation",
                List.of(new GovernanceDtos.FieldError(field, "invalid_origin", "Vui lòng kiểm tra khai báo xuất xứ.")));
    }
}
