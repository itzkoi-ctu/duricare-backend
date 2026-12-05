package ctu.project.duricare.telemetry.iotlab.sample.client;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import ctu.project.duricare.telemetry.iotlab.config.IotLabProperties;
import ctu.project.duricare.telemetry.iotlab.sample.exception.SampleFailure;
import ctu.project.duricare.telemetry.iotlab.sample.service.SampleCodec;

/** Pure server configuration policy; never performs DNS, authentication or HTTP. */
@Component
public record SampleTransportPolicy(boolean allowHttp, String endpointsSha256) {
    public SampleTransportPolicy(
            @Value("${iotlab.targeted-sync.allow-http:${IOTLAB_SAMPLE_ALLOW_HTTP:false}}") boolean allowHttp,
            @Value("${iotlab.targeted-sync.http-endpoints-sha256:${IOTLAB_SAMPLE_HTTP_ENDPOINTS_SHA256:}}") String endpointsSha256) {
        this.allowHttp = allowHttp;
        this.endpointsSha256 = endpointsSha256;
    }

    void validate(IotLabProperties properties) {
        URI auth = base(properties.getAuthUrl()), api = base(properties.getApiUrl());
        if ("http".equals(auth.getScheme()) || "http".equals(api.getScheme())) {
            if (!allowHttp || endpointsSha256 == null || !endpointsSha256.matches("[0-9a-f]{64}")
                    || !endpointsSha256.equals(hash(properties.getAuthUrl(), properties.getApiUrl()))) {
                throw refused();
            }
        }
    }

    static String hash(String auth, String api) {
        Map<String, String> pair = new LinkedHashMap<>();
        pair.put("IOTLAB_API_URL", api);
        pair.put("IOTLAB_AUTH_URL", auth);
        return SampleCodec.sha(SampleCodec.json(pair));
    }

    private static URI base(String raw) {
        try {
            if (raw == null || raw.chars().anyMatch(c -> Character.isISOControl(c) || Character.isWhitespace(c)
                    || Character.isSpaceChar(c) || c == '\\')) {
                throw refused();
            }
            URI uri = URI.create(raw);
            if (!("https".equals(uri.getScheme()) || "http".equals(uri.getScheme())) || uri.getHost() == null
                    || uri.getUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null) {
                throw refused();
            }
            if ("http".equals(uri.getScheme())) {
                if (!ipv4(uri.getHost()) || uri.getPort() < 1 || uri.getPort() > 65535
                        || !uri.getRawPath().matches("[A-Za-z0-9/._~-]*")) {
                    throw refused();
                }
                for (String part : uri.getRawPath().split("/", -1)) {
                    if (part.equals(".") || part.equals("..")) {
                        throw refused();
                    }
                }
            }
            return uri;
        } catch (SampleFailure e) {
            throw e;
        } catch (RuntimeException e) {
            throw refused();
        }
    }

    private static boolean ipv4(String host) {
        String[] parts = host.split("\\.", -1);
        if (parts.length != 4) {
            return false;
        }
        for (String part : parts) {
            if (!part.matches("0|[1-9][0-9]{0,2}") || Integer.parseInt(part) > 255) {
                return false;
            }
        }
        return true;
    }

    /** Exact bases or the internally constructed observations route; never a redirect destination. */
    boolean permitsHttp(URI uri, IotLabProperties properties) {
        validate(properties);
        URI auth = base(properties.getAuthUrl()), api = base(properties.getApiUrl());
        if (uri.equals(auth) || uri.equals(api)) {
            return "http".equals(uri.getScheme());
        }
        return "http".equals(uri.getScheme()) && "http".equals(api.getScheme())
                && uri.getRawAuthority().equals(api.getRawAuthority()) && uri.getRawFragment() == null
                && uri.getRawPath()
                        .equals(api.getRawPath().replaceAll("/+$", "") + "/observations/dataStreamIds/byRange");
    }

    private static SampleFailure refused() {
        return new SampleFailure(503, "ITS_RUNTIME_NOT_READY");
    }
}
