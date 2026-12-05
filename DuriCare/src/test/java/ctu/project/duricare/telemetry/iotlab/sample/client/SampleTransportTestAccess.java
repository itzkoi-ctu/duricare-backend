package ctu.project.duricare.telemetry.iotlab.sample.client;

import java.net.http.HttpResponse.BodySubscriber;

import ctu.project.duricare.telemetry.iotlab.config.IotLabProperties;

/** Test transport cannot be selected by production configuration. */
public final class SampleTransportTestAccess {
    private SampleTransportTestAccess() {
    }
    public static SampleTransport local(IotLabProperties properties) {
        return new SampleTransport(properties, true);
    }
    public static BodySubscriber<byte[]> bounded(int maximum) {
        return new SampleTransport.BoundedBody(maximum);
    }
}
