package ctu.project.duricare.telemetry.iotlab.sample.client;

import java.net.URI;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import ctu.project.duricare.telemetry.iotlab.config.IotLabProperties;
import ctu.project.duricare.telemetry.iotlab.sample.exception.SampleFailure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SampleTransportPolicyTest {
    IotLabProperties properties(String auth, String api) {
        var p = new IotLabProperties();
        p.setUsername("TEST");
        p.setPassword("TEST-only");
        p.setAuthUrl(auth);
        p.setApiUrl(api);
        return p;
    }
    IotLabProperties http() {
        return properties("http://192.0.2.10:8880/auth", "http://192.0.2.10:8026/api");
    }
    SampleTransportPolicy pinned(IotLabProperties p) {
        return new SampleTransportPolicy(true, SampleTransportPolicy.hash(p.getAuthUrl(), p.getApiUrl()));
    }
    void denied(SampleTransportPolicy policy, IotLabProperties p) {
        assertThatThrownBy(() -> policy.validate(p)).isInstanceOf(SampleFailure.class)
                .hasMessage("ITS_RUNTIME_NOT_READY").hasNoCause();
    }
    @Test
    void unicodeSpaceAndControlAreRejectedBeforeHash() {
        for (String x : List.of("\u0085", "\u00a0", "\u2003")) {
            var p = properties("https://example.invalid/a" + x, "https://example.invalid/api");
            denied(new SampleTransportPolicy(false, ""), p);
        }
    }
    @Test
    void defaultHttpsNeedsNoHttpPin() {
        new SampleTransportPolicy(false, "")
                .validate(properties("https://example.invalid/auth", "https://example.invalid/api"));
    }
    @Test
    void validPinIsNotAuthorityWithoutOptIn() {
        var p = http();
        denied(new SampleTransportPolicy(false, SampleTransportPolicy.hash(p.getAuthUrl(), p.getApiUrl())), p);
    }
    @ParameterizedTest
    @ValueSource(strings = {"", "bad", "00", "ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff",
            "ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789ABCD"})
    void invalidOrWrongPinDenied(String pin) {
        denied(new SampleTransportPolicy(true, pin), http());
    }
    @Test
    void exactHttpPairAndMixedPairAccepted() {
        var p = http();
        pinned(p).validate(p);
        p.setApiUrl("https://example.invalid/api");
        pinned(p).validate(p);
    }
    @ParameterizedTest
    @ValueSource(strings = {"http://example.invalid:8880/auth", "http://192.000.2.10:8880/auth",
            "http://3221225994:8880/auth", "http://0xc000020a:8880/auth", "http://[::1]:8880/auth",
            "http://192.0.2.999:8880/auth", "http://192.0.2.10/auth", "http://192.0.2.10:0/auth",
            "http://192.0.2.10:65536/auth", "http://user@192.0.2.10:8880/auth", "http://192.0.2.10:8880/auth?x=y",
            "http://192.0.2.10:8880/auth#x", "http://192.0.2.10:8880/../auth", "http://192.0.2.10:8880/./auth",
            "http://192.0.2.10:8880/%2e%2e/auth", "HTTP://192.0.2.10:8880/auth", "ftp://192.0.2.10:8880/auth",
            " http://192.0.2.10:8880/auth", "http://192.0.2.10:8880/a b"})
    void evenMatchingPinCannotAuthorizeUnsafeUri(String url) {
        var p = http();
        p.setAuthUrl(url);
        denied(pinned(p), p);
    }
    @ParameterizedTest
    @ValueSource(strings = {"https://user@example.invalid/auth", "https://example.invalid/auth?q=1",
            "https://example.invalid/auth#x", "https://example.invalid/a b"})
    void unsafeHttpsBaseDenied(String url) {
        denied(new SampleTransportPolicy(false, ""), properties(url, "https://example.invalid/api"));
    }
    @ParameterizedTest
    @ValueSource(strings = {"http://192.0.2.11:8880/auth", "http://192.0.2.10:8881/auth", "http://192.0.2.10:8880/Auth",
            "http://192.0.2.10:8880/auth/", "https://192.0.2.10:8880/auth"})
    void changingAnyAuthStringInvalidatesHttpPairPin(String url) {
        var p = http();
        var policy = pinned(p);
        p.setAuthUrl(url);
        denied(policy, p);
    }
    @Test
    void changedApiPathInvalidatesPin() {
        var p = http();
        var policy = pinned(p);
        p.setApiUrl(p.getApiUrl() + "/");
        denied(policy, p);
    }
    @Test
    void documentedCanonicalVectorMatchesPython() {
        var p = http();
        assertThat(SampleTransportPolicy.hash(p.getAuthUrl(), p.getApiUrl()))
                .isEqualTo("09c2418a6abb39075b12abaf517ae4c59cd22de4f7798ed752435edd5521d9bd");
    }
    @Test
    void defaultProductionTransportRejectsHttpBeforeReservation() {
        var p = http();
        var transport = new SampleTransport(p);
        assertThatThrownBy(transport::preflight).hasMessage("ITS_RUNTIME_NOT_READY");
    }
    @Test
    void derivedDataRouteKeepsPinnedOriginAndPath() {
        var p = http();
        var policy = pinned(p);
        assertThat(
                policy.permitsHttp(URI.create(p.getApiUrl() + "/observations/dataStreamIds/byRange?top=10&skip=0"), p))
                .isTrue();
        assertThat(policy.permitsHttp(URI.create("http://192.0.2.11:8026/api/observations/dataStreamIds/byRange"), p))
                .isFalse();
        assertThat(policy.permitsHttp(URI.create(p.getApiUrl() + "/other"), p)).isFalse();
    }
    @Test
    void bootDefaultsAreOffAndDoNotValidateEndpointsAtConstruction() {
        new ApplicationContextRunner().withUserConfiguration(SampleTransportPolicy.class).run(c -> {
            assertThat(c).hasNotFailed();
            assertThat(c.getBean(SampleTransportPolicy.class)).isEqualTo(new SampleTransportPolicy(false, ""));
        });
    }
    @Test
    void bootEnvironmentFallbackAndPropertyOverride() {
        new ApplicationContextRunner().withUserConfiguration(SampleTransportPolicy.class)
                .withPropertyValues("IOTLAB_SAMPLE_ALLOW_HTTP=true", "IOTLAB_SAMPLE_HTTP_ENDPOINTS_SHA256=TEST-pinned")
                .run(c -> assertThat(c.getBean(SampleTransportPolicy.class))
                        .isEqualTo(new SampleTransportPolicy(true, "TEST-pinned")));
        new ApplicationContextRunner().withUserConfiguration(SampleTransportPolicy.class)
                .withPropertyValues("IOTLAB_SAMPLE_ALLOW_HTTP=true", "iotlab.targeted-sync.allow-http=false")
                .run(c -> assertThat(c.getBean(SampleTransportPolicy.class).allowHttp()).isFalse());
    }
}
