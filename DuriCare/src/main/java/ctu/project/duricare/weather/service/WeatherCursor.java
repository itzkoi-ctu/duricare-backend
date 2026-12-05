package ctu.project.duricare.weather.service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

import ctu.project.duricare.identity.security.JwtService;
import ctu.project.duricare.weather.exception.WeatherFailure;

public final class WeatherCursor {
    public record Token(String version, String actor, long farm, long revision, String type, String filterHash,
            Instant knownAt, UUID snapshot, String selectionHash, int limit, int nextOrdinal, Instant expiresAt) {
    }
    private final JwtService signatures;
    public record JobToken(String version, String actor, String filterHash, Long farm, String status, Instant from,
            Instant to, int limit, Instant lastCreated, UUID lastId, Instant expiresAt) {
    }
    public WeatherCursor(JwtService signatures) {
        this.signatures = signatures;
    }
    public String encode(Token token) {
        byte[] body = WeatherJson.json(token).getBytes(StandardCharsets.UTF_8);
        if (body.length > 1024) {
            throw WeatherFailure.invalid("invalid_cursor");
        }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(body) + "."
                + Base64.getUrlEncoder().withoutPadding().encodeToString(signatures.signWeatherCursor(body));
    }
    public Token decode(String encoded, String actor, long farm, String type) {
        try {
            if (encoded == null || encoded.length() > 1500) {
                throw bad();
            }
            String[] parts = encoded.split("\\.", -1);
            if (parts.length != 2) {
                throw bad();
            }
            byte[] body = Base64.getUrlDecoder().decode(parts[0]), signature = Base64.getUrlDecoder().decode(parts[1]);
            if (body.length > 1024 || !signatures.verifyWeatherCursor(body, signature)) {
                throw bad();
            }
            var t = WeatherJson.JSON.readValue(body, Token.class);
            if (!"WX-CURSOR-2".equals(t.version()) || !actor.equals(t.actor()) || farm != t.farm()
                    || !type.equals(t.type()) || t.snapshot() == null || t.knownAt() == null || t.expiresAt() == null
                    || t.filterHash() == null || t.selectionHash() == null || t.nextOrdinal() < 0
                    || t.nextOrdinal() > 3000 || t.limit() < 1 || t.limit() > 500) {
                throw bad();
            }
            return t;
        } catch (WeatherFailure f) {
            throw f;
        } catch (RuntimeException bad) {
            throw bad();
        }
    }
    public String encodeJob(JobToken token) {
        byte[] b = WeatherJson.json(token).getBytes(StandardCharsets.UTF_8);
        if (b.length > 1024) {
            throw bad();
        }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b) + "."
                + Base64.getUrlEncoder().withoutPadding().encodeToString(signatures.signWeatherCursor(b));
    }
    public JobToken decodeJob(String encoded, String actor) {
        try {
            if (encoded == null || encoded.length() > 1500) {
                throw bad();
            }
            var p = encoded.split("\\.", -1);
            if (p.length != 2) {
                throw bad();
            }
            byte[] b = Base64.getUrlDecoder().decode(p[0]);
            if (b.length > 1024 || !signatures.verifyWeatherCursor(b, Base64.getUrlDecoder().decode(p[1]))) {
                throw bad();
            }
            var t = WeatherJson.JSON.readValue(b, JobToken.class);
            if (!"WX-JOB-CURSOR-1".equals(t.version()) || !actor.equals(t.actor()) || t.from() == null || t.to() == null
                    || t.lastCreated() == null || t.lastId() == null || t.expiresAt() == null || t.limit() < 1
                    || t.limit() > 100) {
                throw bad();
            }
            return t;
        } catch (WeatherFailure f) {
            throw f;
        } catch (RuntimeException bad) {
            throw bad();
        }
    }
    private static WeatherFailure bad() {
        return WeatherFailure.invalid("invalid_cursor");
    }
}
