package ctu.project.duricare.weather.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.TreeSet;

import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public final class WeatherJson {
    public static final JsonMapper JSON = JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build();
    private WeatherJson() {
    }
    public static String hash(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
    public static String hash(String text) {
        return hash(text.getBytes(StandardCharsets.UTF_8));
    }
    public static String canonical(Object value) {
        return canonicalNode(JSON.valueToTree(value));
    }
    private static String canonicalNode(JsonNode node) {
        if (node.isObject()) {
            var keys = new TreeSet<String>();
            node.propertyNames().forEach(keys::add);
            var parts = new ArrayList<String>();
            for (var key : keys) {
                parts.add(JSON.writeValueAsString(key) + ":" + canonicalNode(node.get(key)));
            }
            return "{" + String.join(",", parts) + "}";
        }
        if (node.isArray()) {
            var parts = new ArrayList<String>();
            for (var item : node) {
                parts.add(canonicalNode(item));
            }
            return "[" + String.join(",", parts) + "]";
        }
        if (node.isNumber()) {
            var n = new BigDecimal(node.asString());
            return n.signum() == 0 ? "0" : n.stripTrailingZeros().toPlainString();
        }
        return JSON.writeValueAsString(node);
    }
    public static String json(Object value) {
        return JSON.writeValueAsString(value);
    }
}
