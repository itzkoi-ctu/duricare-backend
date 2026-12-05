package ctu.project.duricare.telemetry.source.service;

import tools.jackson.databind.json.JsonMapper;

/** Codec fixtures only; production does not expose the shared mutable mapper. */
public final class ZoneSourceCodecTestAccess {
    private ZoneSourceCodecTestAccess() {
    }
    public static final JsonMapper JSON = ZoneSourceCodec.JSON;
}
