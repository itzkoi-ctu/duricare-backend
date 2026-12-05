package ctu.project.duricare.farm.layout.controller;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Set;

import tools.jackson.core.StreamReadConstraints;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.farm.layout.exception.FarmVisualFailure;
import ctu.project.duricare.farm.layout.service.FarmVisualLayoutRules;
import ctu.project.duricare.farm.layout.service.FarmVisualVersion;

/** Endpoint-local strict parser; never changes the application's shared mapper. */
public final class FarmVisualRequestCodec {
    private static final Set<String> ROOT = Set.of("operationId", "expectedVersion", "expectedZoneCatalogHash",
            "items");
    private static final Set<String> ITEM = Set.of("zoneId", "x", "y", "width", "height", "zIndex");
    private static final JsonMapper JSON = JsonMapper
            .builder(JsonFactory.builder()
                    .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(5)
                            .maxStringLength(FarmVisualLayoutRules.MAX_BODY_BYTES).maxNumberLength(20).build())
                    .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build())
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();

    public FarmVisualLayoutRules.Save read(InputStream input, String contentEncoding) {
        if (contentEncoding != null) {
            throw new FarmVisualFailure(415, "FV_CONTENT_ENCODING_UNSUPPORTED");
        }
        final byte[] body;
        try {
            body = input.readNBytes(FarmVisualLayoutRules.MAX_BODY_BYTES + 1);
        } catch (IOException disconnected) {
            throw FarmVisualFailure.invalid("FV_REQUEST_INVALID");
        }
        if (body.length > FarmVisualLayoutRules.MAX_BODY_BYTES) {
            throw new FarmVisualFailure(413, "FV_REQUEST_TOO_LARGE");
        }
        try {
            // Jackson also accepts non-UTF8 input encodings; this route accepts UTF8 only.
            String text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(body)).toString();
            JsonNode root = JSON.readTree(text);
            exact(root, ROOT);
            var id = FarmVisualLayoutRules.operationId(string(root.get("operationId"), "FV_REQUEST_INVALID"));
            String version = string(root.get("expectedVersion"), "FV_VERSION_INVALID");
            FarmVisualVersion.parse(version);
            String hash = string(root.get("expectedZoneCatalogHash"), "FV_CATALOG_HASH_INVALID");
            JsonNode items = root.get("items");
            if (!items.isArray() || items.size() > FarmVisualLayoutRules.MAX_ZONES) {
                throw FarmVisualFailure.invalid("FV_REQUEST_INVALID");
            }
            var placements = new ArrayList<FarmVisualLayoutRules.Placement>();
            for (var item : items) {
                exact(item, ITEM);
                long zone = number(item.get("zoneId"), 1, Long.MAX_VALUE);
                int x = (int) number(item.get("x"), 0, 9999);
                int y = (int) number(item.get("y"), 0, 9999);
                int width = (int) number(item.get("width"), 1, 10000);
                int height = (int) number(item.get("height"), 1, 10000);
                int layer = (int) number(item.get("zIndex"), 0, 199);
                placements.add(new FarmVisualLayoutRules.Placement(zone, x, y, width, height, layer));
            }
            return new FarmVisualLayoutRules.Save(id, version, hash, placements);
        } catch (FarmVisualFailure problem) {
            throw problem;
        } catch (CharacterCodingException | RuntimeException malformed) {
            throw FarmVisualFailure.invalid("FV_REQUEST_INVALID");
        }
    }

    private static void exact(JsonNode node, Set<String> keys) {
        if (node == null || !node.isObject() || node.size() != keys.size()) {
            throw FarmVisualFailure.invalid("FV_REQUEST_INVALID");
        }
        for (String key : keys) {
            if (!node.has(key)) {
                throw FarmVisualFailure.invalid("FV_REQUEST_INVALID");
            }
        }
    }

    private static String string(JsonNode node, String code) {
        if (node == null || !node.isString()) {
            throw FarmVisualFailure.invalid(code);
        }
        return node.stringValue();
    }

    private static long number(JsonNode node, long min, long max) {
        if (node == null || !node.isIntegralNumber() || !node.canConvertToLong()) {
            throw FarmVisualFailure.invalid("FV_GEOMETRY_INVALID");
        }
        long value = node.longValue();
        if (value < min || value > max) {
            throw FarmVisualFailure.invalid("FV_GEOMETRY_INVALID");
        }
        return value;
    }
}
