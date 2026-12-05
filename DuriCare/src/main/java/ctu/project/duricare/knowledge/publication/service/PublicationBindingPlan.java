package ctu.project.duricare.knowledge.publication.service;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import com.google.genai.Client;
import io.qdrant.client.QdrantClient;
import org.springframework.ai.google.genai.embedding.GoogleGenAiEmbeddingConnectionDetails;
import org.springframework.ai.google.genai.text.GoogleGenAiTextEmbeddingModel;
import org.springframework.beans.factory.ListableBeanFactory;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ResourceLoader;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.knowledge.publication.client.SpringAiPublicationEmbedding;
import ctu.project.duricare.knowledge.publication.config.PublicationConfig;
import ctu.project.duricare.knowledge.publication.dto.PublicationDtos;
import ctu.project.duricare.knowledge.publication.port.PublicationEmbeddingPort;
import ctu.project.duricare.knowledge.publication.port.PublicationVectorPort;
import ctu.project.duricare.knowledge.retrieval.port.GovernedQueryPort;

/** Offline construction/profile checks plus an explicitly pinned operator acceptance
 * record. Its hash authenticates supplied bytes, not the truth of external evidence.
 * No live acceptance or historical legacy identity can be inferred at startup. */
public record PublicationBindingPlan(Client embeddingClient, QdrantClient vectorClient,
        PublicationDtos.Fingerprint fingerprint, String legacy, String contentField) implements AutoCloseable {
    @Override
    public void close() {
        embeddingClient.close();
    }
    private static final String PREFIX = "knowledge.publication.bindings.";
    private static final Set<String> KEYS = Set.of("format", "provider", "springAiVersion", "googleGenAiVersion",
            "modelId", "modelRevision", "dimension", "distance", "governedCollection", "legacyCollection",
            "documentTask", "queryTask", "preprocessing", "normalization", "truncation", "providerStatus",
            "providerEvidenceReference", "providerEvidenceSha256", "legacyStatus", "legacyEvidenceReference",
            "legacyEvidenceSha256");

    static PublicationBindingPlan load(Environment env, ResourceLoader resources, ListableBeanFactory beans,
            PublicationConfig config) {
        config.requireApi();
        if (!Boolean.FALSE.equals(env.getProperty("spring.ai.vectorstore.qdrant.initialize-schema", Boolean.class))) {
            throw unavailable("QDRANT_INITIALIZATION_MUST_BE_DISABLED");
        }
        var identity = config.fingerprint();
        boolean reader = env.getProperty("knowledge.governed-retrieval.enabled", Boolean.class, false);
        boolean worker = env.getProperty("knowledge.publication.worker-enabled", Boolean.class, false);
        if (worker) {
            single(beans, PublicationEmbeddingPort.class, "publicationEmbeddingPort");
            single(beans, PublicationVectorPort.class, "publicationVectorPort");
        }
        if (reader) {
            single(beans, GovernedQueryPort.class, "governedQueryPort");
        }
        String legacy = env.getProperty("spring.ai.vectorstore.qdrant.collection-name", "");
        String content = env.getProperty("spring.ai.vectorstore.qdrant.content-field-name", "doc_content");
        if (legacy.isBlank() || content.isBlank() || legacy.equals(identity.collection())) {
            throw unavailable("COLLECTION");
        }
        var record = manifest(env, resources);
        exact(record, "format", "RAG-BIND-1");
        exact(record, "provider", "GOOGLE_GENAI_DEVELOPER_API");
        exact(record, "springAiVersion", "2.0.1");
        exact(record, "googleGenAiVersion", "1.65.0");
        if (!"1.65.0".equals(Client.class.getPackage().getImplementationVersion())
                || !"2.0.1".equals(GoogleGenAiTextEmbeddingModel.class.getPackage().getImplementationVersion())) {
            throw unavailable("SDK_VERSION");
        }
        // Intentionally narrow supported profile; other models/dimensions need a
        // separately accepted implementation, never a fabricated same-size space.
        if (!"gemini-embedding-001".equals(identity.embeddingModelId())
                || !"001".equals(identity.embeddingModelRevision()) || identity.dimension() != 3072) {
            throw unavailable("MODEL_PROFILE");
        }
        exact(record, "modelId", identity.embeddingModelId());
        exact(record, "modelRevision", identity.embeddingModelRevision());
        if (!(record.get("dimension") instanceof Integer d) || d != identity.dimension()) {
            throw unavailable("DIMENSION");
        }
        exact(record, "distance", "COSINE");
        exact(record, "governedCollection", identity.collection());
        exact(record, "legacyCollection", legacy);
        exact(record, "documentTask", "RETRIEVAL_DOCUMENT");
        exact(record, "queryTask", "RETRIEVAL_QUERY");
        exact(record, "preprocessing", "EXACT_CONTENT_V1");
        exact(record, "normalization", "NONE");
        exact(record, "truncation", "CLIENT_NONE_REJECT_REPORTED_TRUNCATION");
        accepted(record, "provider");
        if (reader) {
            accepted(record, "legacy");
        }
        String connectionName = env.getProperty(PREFIX + "connection-bean-name", "");
        String vectorName = env.getProperty(PREFIX + "qdrant-bean-name", "");
        var connection = named(beans, GoogleGenAiEmbeddingConnectionDetails.class, connectionName);
        var vector = named(beans, QdrantClient.class, vectorName);
        var client = connection.getGenAiClient();
        if (client == null || client.vertexAI()) {
            throw unavailable("PROVIDER_MODE");
        }
        // Reuse the explicitly selected embedding connection's credential, never
        // mutate/close its legacy client. Own a bounded transport for this port.
        var owned = SpringAiPublicationEmbedding.boundedClient(connection.getApiKey(),
                "https://generativelanguage.googleapis.com");
        return new PublicationBindingPlan(owned, vector, identity, legacy, content);
    }

    public PublicationEmbeddingPort embedding(String task) {
        return new SpringAiPublicationEmbedding(embeddingClient, fingerprint, task);
    }

    private static void single(ListableBeanFactory beans, Class<?> type, String name) {
        var names = beans.getBeanNamesForType(type, true, false);
        if (names.length != 1 || !names[0].equals(name)) {
            throw unavailable("AMBIGUOUS_PORT");
        }
    }

    private static <T> T named(ListableBeanFactory beans, Class<T> type, String name) {
        var names = beans.getBeanNamesForType(type, true, false);
        if (name.isBlank() || names.length != 1 || !names[0].equals(name)) {
            throw unavailable("PROVIDER_BEAN");
        }
        return beans.getBean(name, type);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> manifest(Environment env, ResourceLoader resources) {
        String location = env.getProperty(PREFIX + "manifest-location", "");
        String expected = env.getProperty(PREFIX + "manifest-sha256", "");
        if (!localManifestLocation(location) || !expected.matches("[a-f0-9]{64}")) {
            throw unavailable("MANIFEST_REQUIRED");
        }
        try (var in = resources.getResource(location).getInputStream()) {
            byte[] bytes = in.readNBytes(65_537);
            if (bytes.length > 65_536) {
                throw unavailable("MANIFEST_SIZE");
            }
            String text = new String(bytes, StandardCharsets.UTF_8);
            // Digest exact bytes through the existing UTF-8 hash, refusing invalid
            // UTF-8 or alternate newline bytes after the operator pins the file.
            if (!Arrays.equals(bytes, text.getBytes(StandardCharsets.UTF_8))
                    || !PublicationCanonical.hash(text).equals(expected)) {
                throw unavailable("MANIFEST_HASH");
            }
            var parser = JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();
            var value = parser.readValue(text, Map.class);
            if (value == null || !value.keySet().equals(KEYS)) {
                throw unavailable("MANIFEST_SHAPE");
            }
            return value;
        } catch (IOException | JacksonException failure) {
            throw unavailable("MANIFEST_READ");
        }
    }

    /** Lexical allowlist only: never probe a suspect path with exists/realpath.
     * Local mounts, symlinks and the deployed classpath remain operator-owned. */
    private static boolean localManifestLocation(String location) {
        if (location.startsWith("classpath:")) {
            return localManifestPath(location.substring("classpath:".length()), false);
        }
        try {
            URI uri = new URI(location);
            if (!"file".equals(uri.getScheme()) || uri.isOpaque() || uri.getRawAuthority() != null
                    || uri.getRawQuery() != null || uri.getRawFragment() != null) {
                return false;
            }
            String raw = uri.getRawPath();
            // Reject encoded separators/drive syntax and double-encoding rather
            // than rely on different URL/filesystem decoding rules on each OS.
            if (raw == null || raw.toLowerCase(Locale.ROOT).matches(".*%(2f|5c|3a|25).*")) {
                return false;
            }
            return localManifestPath(uri.getPath(), true);
        } catch (URISyntaxException invalid) {
            return false;
        }
    }

    private static boolean localManifestPath(String path, boolean file) {
        if (path == null || path.isEmpty() || path.startsWith("//") || (file && !path.startsWith("/"))
                || path.indexOf('\\') >= 0 || path.indexOf('%') >= 0 || path.indexOf('?') >= 0 || path.indexOf('#') >= 0
                || path.chars().anyMatch(Character::isISOControl)) {
            return false;
        }
        String portable = path;
        if (file && path.matches("/[A-Za-z]:/.*")) {
            portable = path.substring(3);
        }
        if (portable.indexOf(':') >= 0) {
            return false;
        }
        for (String segment : portable.split("/")) {
            if (segment.equals(".") || segment.equals("..")) {
                return false;
            }
        }
        return true;
    }

    private static void accepted(Map<String, Object> record, String kind) {
        exact(record, kind + "Status", "OPERATOR_ACCEPTED");
        Object reference = record.get(kind + "EvidenceReference"), hash = record.get(kind + "EvidenceSha256");
        if (!(reference instanceof String ref) || ref.isBlank() || ref.length() > 300
                || !(hash instanceof String digest) || !digest.matches("[a-f0-9]{64}")) {
            throw unavailable("EVIDENCE_REQUIRED");
        }
    }
    private static void exact(Map<String, Object> record, String key, Object value) {
        if (!Objects.equals(record.get(key), value)) {
            throw unavailable("PROFILE_" + key.toUpperCase(Locale.ROOT));
        }
    }
    private static IllegalStateException unavailable(String code) {
        return new IllegalStateException("PUBLICATION_PROVIDER_BINDING_NOT_READY:" + code);
    }
}
