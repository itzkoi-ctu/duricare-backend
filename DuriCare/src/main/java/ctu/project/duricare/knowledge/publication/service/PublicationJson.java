package ctu.project.duricare.knowledge.publication.service;

import java.util.Collection;

import tools.jackson.databind.JavaType;
import tools.jackson.databind.JsonNode;

/** Serialization operations on the original publication mapper; callers cannot mutate it. */
public final class PublicationJson {
    private PublicationJson() {
    }
    public static JsonNode readTree(String value) {
        return PublicationCanonical.JSON.readTree(value);
    }
    public static JsonNode readTree(byte[] value) {
        return PublicationCanonical.JSON.readTree(value);
    }
    public static String writeValueAsString(Object value) {
        return PublicationCanonical.JSON.writeValueAsString(value);
    }
    public static <T> T readValue(String value, Class<T> type) {
        return PublicationCanonical.JSON.readValue(value, type);
    }
    public static <T> T convertValue(Object value, Class<T> type) {
        return PublicationCanonical.JSON.convertValue(value, type);
    }
    public static <T> T convertValue(Object value, JavaType type) {
        return PublicationCanonical.JSON.convertValue(value, type);
    }
    public static <T> T treeToValue(JsonNode value, Class<T> type) {
        return PublicationCanonical.JSON.treeToValue(value, type);
    }
    public static JavaType collectionType(Class<? extends Collection> collection, Class<?> element) {
        return PublicationCanonical.JSON.getTypeFactory().constructCollectionType(collection, element);
    }
    public static JsonNode textNode(String value) {
        return PublicationCanonical.JSON.getNodeFactory().stringNode(value);
    }
}
