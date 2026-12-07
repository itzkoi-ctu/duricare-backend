package ctu.project.duricare.care.planning.service;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

import ctu.project.duricare.care.planning.exception.CarePlanFailure;

/** Opaque context binding; authorization is still enforced independently on every page. */
public final class CareCursor {
    private CareCursor() {
    }

    public static String encode(String kind, long farm, long zone, UUID last) {
        String body = "CCP-CURSOR-1|" + kind + "|" + farm + "|" + zone + "|" + last;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(body.getBytes(StandardCharsets.UTF_8));
    }

    public static UUID decode(String cursor, String kind, long farm, long zone) {
        if (cursor == null || cursor.equals("0")) {
            return new UUID(0, 0);
        }
        try {
            if (cursor.length() > 256 || cursor.contains("=")) {
                throw new IllegalArgumentException();
            }
            String body = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            String prefix = "CCP-CURSOR-1|" + kind + "|" + farm + "|" + zone + "|";
            if (!body.startsWith(prefix)) {
                throw new IllegalArgumentException();
            }
            UUID id = CareValue.uuid(body.substring(prefix.length()));
            if (!encode(kind, farm, zone, id).equals(cursor)) {
                throw new IllegalArgumentException();
            }
            return id;
        } catch (RuntimeException invalid) {
            throw CarePlanFailure.invalid("afterId");
        }
    }
}
