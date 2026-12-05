package ctu.project.duricare.telemetry.mqtt.repository;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.HexFormat;
import java.util.regex.Pattern;

import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import ctu.project.duricare.telemetry.mqtt.exception.MqttSoilFailure;
import ctu.project.duricare.telemetry.source.repository.SourceSchemaCheck;

@Component
@RequiredArgsConstructor
public class MqttSoilCatalog {
    private final MqttSoilRepository repository;
    private final SourceSchemaCheck source;

    public void requireReady() {
        source.requireExpanded();
        if (!source.legacyUniquePresent() || !repository.guardsMatch(hashes())) {
            throw new MqttSoilFailure(503, "MS_SCHEMA_NOT_READY");
        }
    }

    private static Map<String, String> hashes() {
        try (var in = new ClassPathResource("db/mqtt-soil-expand.sql").getInputStream()) {
            String sql = new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
            var match = Pattern.compile("CREATE FUNCTION (ms_\\w+)\\(\\) RETURNS trigger LANGUAGE plpgsql SET search_path FROM CURRENT AS \\$\\$(.*?)\\$\\$;", Pattern.DOTALL).matcher(sql);
            var hashes = new LinkedHashMap<String, String>();
            while (match.find()) {
                hashes.put(match.group(1), HexFormat.of().formatHex(MessageDigest.getInstance("MD5")
                        .digest(match.group(2).getBytes(StandardCharsets.UTF_8))));
            }
            if (hashes.size() != 3) {
                throw new IllegalStateException();
            }
            return hashes;
        } catch (Exception invalid) {
            throw new MqttSoilFailure(503, "MS_SCHEMA_NOT_READY");
        }
    }
}
