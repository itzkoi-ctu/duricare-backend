package ctu.project.duricare.farm.layout.service;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.farm.layout.controller.FarmVisualRequestCodec;
import ctu.project.duricare.farm.layout.exception.FarmVisualFailure;

/** Executable offline checks for the draft protocol only, not DB/HTTP acceptance. */
public final class FarmVisualProtocolChecks {
    private static final List<String> PASSED = new ArrayList<>();
    private static final FarmVisualRequestCodec CODEC = new FarmVisualRequestCodec();
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static void check(String name, boolean passed) {
        if (!passed) {
            throw new AssertionError(name);
        }
        PASSED.add(name);
    }

    private static void failure(String name, int status, String code, Runnable work) {
        try {
            work.run();
        } catch (FarmVisualFailure error) {
            check(name, status == error.status() && code.equals(error.code()));
            return;
        }
        throw new AssertionError(name + ": expected rejection");
    }

    private static FarmVisualLayoutRules.Save read(String body) {
        return CODEC.read(new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8)), null);
    }

    public static void main(String[] args) throws Exception {
        var examples = JSON.readTree(Files.readString(Path.of(args[0]), StandardCharsets.UTF_8));
        String body = JSON.writeValueAsString(examples.get("request"));
        var request = read(body);
        check("smallGoldenHash",
                FarmVisualLayoutRules.requestHash(4, 11, request).equals(examples.get("requestSha256").stringValue()));
        check("smallCanonicalBytes", FarmVisualLayoutRules.canonicalRequest(4, 11, request)
                .equals(examples.get("canonicalRequestUtf8").stringValue()));
        check("catalogGoldenHash", FarmVisualLayoutRules.catalogHash(4, Map.of(42L, "ZONE-B", 41L, "ZONE-A"))
                .equals(examples.get("catalogSha256").stringValue()));
        var largeNode = examples.get("largeVersion");
        var large = read(JSON.writeValueAsString(largeNode.get("request")));
        check("largeGoldenHash",
                FarmVisualLayoutRules.requestHash(4, 11, large).equals(largeNode.get("requestSha256").stringValue()));
        check("largeVersionExactSuccessor",
                FarmVisualVersion.wire(FarmVisualVersion.successor(FarmVisualVersion.parse(large.expectedVersion())))
                        .equals(largeNode.get("appliedVersion").stringValue()));
        for (String version : List.of("0", "1", "999", "1000", "1001", "9007199254740992", "9007199254740993",
                "9223372036854775806", "9223372036854775807")) {
            check("versionRoundTrip:" + version,
                    FarmVisualVersion.wire(FarmVisualVersion.parse(version)).equals(version));
        }
        for (String version : List.of("", "00", "01", "+1", "-1", " 1", "1 ", "1\n", "1.0", "1e3", "１",
                "9223372036854775808", "10000000000000000000")) {
            failure("invalidVersion:" + JSON.writeValueAsString(version), 400, "FV_VERSION_INVALID",
                    () -> FarmVisualVersion.parse(version));
        }
        failure("nullVersion", 400, "FV_VERSION_INVALID", () -> FarmVisualVersion.parse(null));
        check("noFormerSaveCap", FarmVisualVersion.successor(999) == 1000 && FarmVisualVersion.successor(1000) == 1001);
        check("lastBigintSuccessor", FarmVisualVersion.successor(Long.MAX_VALUE - 1) == Long.MAX_VALUE);
        failure("bigintExhaustion", 409, "FV_VERSION_EXHAUSTED", () -> FarmVisualVersion.successor(Long.MAX_VALUE));
        failure("negativeInternalVersion", 400, "FV_VERSION_INVALID", () -> FarmVisualVersion.successor(-1));
        failure("numericVersionWire", 400, "FV_VERSION_INVALID",
                () -> read(body.replace("\"expectedVersion\":\"0\"", "\"expectedVersion\":0")));
        failure("booleanVersionWire", 400, "FV_VERSION_INVALID",
                () -> read(body.replace("\"expectedVersion\":\"0\"", "\"expectedVersion\":true")));
        failure("nullVersionWire", 400, "FV_VERSION_INVALID",
                () -> read(body.replace("\"expectedVersion\":\"0\"", "\"expectedVersion\":null")));
        failure("duplicateJsonKey", 400, "FV_REQUEST_INVALID", () -> read(
                body.replace("\"expectedVersion\":\"0\"", "\"expectedVersion\":\"0\",\"expectedVersion\":\"0\"")));
        failure("unknownRootKey", 400, "FV_REQUEST_INVALID",
                () -> read(body.substring(0, body.length() - 1) + ",\"actorId\":11}"));
        failure("unknownPlacementKey", 400, "FV_REQUEST_INVALID",
                () -> read(body.replace("\"zoneId\":41", "\"farmId\":4,\"zoneId\":41")));
        failure("missingPlacementKey", 400, "FV_REQUEST_INVALID", () -> read(body.replace("\"x\":1000,", "")));
        failure("jsonTrailingToken", 400, "FV_REQUEST_INVALID", () -> read(body + " {}"));
        failure("malformedJson", 400, "FV_REQUEST_INVALID", () -> read("{"));
        failure("nonObjectJson", 400, "FV_REQUEST_INVALID", () -> read("[]"));
        failure("fractionalGeometry", 400, "FV_GEOMETRY_INVALID",
                () -> read(body.replace("\"x\":1000", "\"x\":1000.0")));
        failure("stringGeometry", 400, "FV_GEOMETRY_INVALID", () -> read(body.replace("\"x\":1000", "\"x\":\"1000\"")));
        failure("hugeZoneId", 400, "FV_GEOMETRY_INVALID",
                () -> read(body.replace("\"zoneId\":41", "\"zoneId\":9223372036854775808")));
        failure("outOfCanvas", 400, "FV_GEOMETRY_INVALID",
                () -> read(body.replace("\"width\":3000", "\"width\":10000")));
        failure("layerOverflow", 400, "FV_GEOMETRY_INVALID",
                () -> read(body.replace("\"zIndex\":0", "\"zIndex\":200")));
        failure("zeroWidth", 400, "FV_GEOMETRY_INVALID", () -> read(body.replace("\"width\":3000", "\"width\":0")));
        failure("negativeCoordinate", 400, "FV_GEOMETRY_INVALID", () -> read(body.replace("\"x\":1000", "\"x\":-1")));
        failure("invalidHash", 400, "FV_CATALOG_HASH_INVALID",
                () -> read(body.replace(request.expectedZoneCatalogHash(), "bad")));
        failure("shortUuid", 400, "FV_REQUEST_INVALID",
                () -> read(body.replace(request.operationId().toString(), "1-1-1-1-1")));
        failure("gzipRejected", 415, "FV_CONTENT_ENCODING_UNSUPPORTED",
                () -> CODEC.read(new ByteArrayInputStream(new byte[0]), "gzip"));
        failure("malformedUtf8", 400, "FV_REQUEST_INVALID",
                () -> CODEC.read(new ByteArrayInputStream(new byte[]{(byte) 0xC3, 0x28}), null));
        var measured = new InputStream() {
            int count;
            @Override
            public int read() {
                count++;
                return ' ';
            }
            @Override
            public byte[] readNBytes(int length) {
                count = length;
                return new byte[length];
            }
        };
        failure("boundedOversizeRead", 413, "FV_REQUEST_TOO_LARGE", () -> CODEC.read(measured, null));
        check("oversizeReadsAtMostLimitPlusOne", measured.count == 65537);
        failure("malformedUtf16Bytes", 400, "FV_REQUEST_INVALID",
                () -> CODEC.read(new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_16)), null));
        String padded = body + " ".repeat(65536 - body.getBytes(StandardCharsets.UTF_8).length);
        check("exactBodyByteBoundary", read(padded).equals(request));
        failure("oneByteOverBodyLimit", 413, "FV_REQUEST_TOO_LARGE", () -> read(padded + " "));
        failure("duplicateZoneId", 400, "FV_ZONE_DUPLICATE", () -> new FarmVisualLayoutRules.Save(request.operationId(),
                "0", request.expectedZoneCatalogHash(), List.of(request.items().get(0), request.items().get(0))));
        var placements = new ArrayList<FarmVisualLayoutRules.Placement>();
        for (int i = 1; i <= 200; i++) {
            placements.add(new FarmVisualLayoutRules.Placement(i, 0, 0, 10000, 10000, 199));
        }
        check("twoHundredOverlappingPlacementsAllowed", new FarmVisualLayoutRules.Save(request.operationId(), "0",
                request.expectedZoneCatalogHash(), placements).items().size() == 200);
        placements.add(new FarmVisualLayoutRules.Placement(201, 0, 0, 1, 1, 0));
        failure("tooManyPlacements", 400, "FV_REQUEST_INVALID",
                () -> new FarmVisualLayoutRules.Save(request.operationId(), "0", request.expectedZoneCatalogHash(),
                        placements));
        var p1 = new FarmVisualLayoutRules.Placement(1, 0, 0, 1, 1, 0);
        var p2 = new FarmVisualLayoutRules.Placement(2, 0, 0, 1, 1, 0);
        var reversed = new FarmVisualLayoutRules.Save(request.operationId(), "0", request.expectedZoneCatalogHash(),
                List.of(p2, p1));
        var sorted = new FarmVisualLayoutRules.Save(request.operationId(), "0", request.expectedZoneCatalogHash(),
                List.of(p1, p2));
        check("placementOrderIndependentHash", FarmVisualLayoutRules.requestHash(4, 11, reversed)
                .equals(FarmVisualLayoutRules.requestHash(4, 11, sorted)));
        check("actorBoundHash", !FarmVisualLayoutRules.requestHash(4, 11, request)
                .equals(FarmVisualLayoutRules.requestHash(4, 12, request)));
        check("farmBoundHash", !FarmVisualLayoutRules.requestHash(4, 11, request)
                .equals(FarmVisualLayoutRules.requestHash(5, 11, request)));
        var otherOperation = new FarmVisualLayoutRules.Save(UUID.randomUUID(), "0", request.expectedZoneCatalogHash(),
                request.items());
        check("operationUuidIsLookupKeyNotHash", FarmVisualLayoutRules.requestHash(4, 11, request)
                .equals(FarmVisualLayoutRules.requestHash(4, 11, otherOperation)));
        var original = new ArrayList<>(request.items());
        var immutable = new FarmVisualLayoutRules.Save(request.operationId(), "0", request.expectedZoneCatalogHash(),
                original);
        original.clear();
        check("requestDefensiveCopy", immutable.items().size() == 1);
        check("catalogCaseSensitive", !FarmVisualLayoutRules.catalogHash(4, Map.of(41L, "zone-a"))
                .equals(FarmVisualLayoutRules.catalogHash(4, Map.of(41L, "ZONE-A"))));
        check("catalogDoesNotTrim", !FarmVisualLayoutRules.catalogHash(4, Map.of(41L, "ZONE-A "))
                .equals(FarmVisualLayoutRules.catalogHash(4, Map.of(41L, "ZONE-A"))));
        failure("catalogNewlineRefused", 503, "FV_ZONE_CATALOG_UNSUPPORTED",
                () -> FarmVisualLayoutRules.catalogHash(4, Map.of(41L, "ZONE\nA")));
        var manyZones = new HashMap<Long, String>();
        for (long i = 1; i <= 201; i++) {
            manyZones.put(i, "Z" + i);
        }
        failure("farmZoneSentinel", 422, "FV_FARM_ZONE_LIMIT", () -> FarmVisualLayoutRules.catalogHash(4, manyZones));
        System.out.println(JSON.writeValueAsString(Map.of("status", "PASS", "checks", PASSED, "pass", PASSED.size(),
                "fail", 0, "scope", "DRAFT_PROTOCOL_ONLY_NOT_DATABASE_OR_HTTP")));
    }
}
