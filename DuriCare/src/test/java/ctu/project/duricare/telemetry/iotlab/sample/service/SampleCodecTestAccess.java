package ctu.project.duricare.telemetry.iotlab.sample.service;

import tools.jackson.databind.json.JsonMapper;

/** Codec fixtures only; production does not expose the shared mutable mapper. */
public final class SampleCodecTestAccess {
    private SampleCodecTestAccess() {
    }
    public static final JsonMapper JSON = SampleCodec.JSON;
}
