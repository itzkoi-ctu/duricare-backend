package ctu.project.duricare.telemetry.source.service;

import java.time.Clock;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import ctu.project.duricare.telemetry.mqtt.repository.MqttSoilRepository;
import ctu.project.duricare.telemetry.mqtt.exception.MqttSoilFailure;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.platform.exception.ResourceNotFoundException;
import ctu.project.duricare.telemetry.mqtt.service.MqttRoutingValidator;
import ctu.project.duricare.telemetry.mqtt.service.MqttRoutingValidator.Rejection;
import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.dto.SourceDtos;
import ctu.project.duricare.telemetry.source.entity.SourceNode;
import ctu.project.duricare.telemetry.source.entity.SourceProvider;
import ctu.project.duricare.telemetry.source.entity.SourceStream;
import ctu.project.duricare.telemetry.source.exception.SourceIdentityException;
import ctu.project.duricare.telemetry.source.repository.SourceNodeRepository;
import ctu.project.duricare.telemetry.source.repository.SourceProviderRepository;
import ctu.project.duricare.telemetry.source.repository.SourceSchemaCheck;
import ctu.project.duricare.telemetry.source.repository.SourceStreamRepository;

@Service
@Transactional
public class SourceRegistryService implements ISourceRegistryService {
    private final SourceProviderRepository providers;
    private final SourceNodeRepository nodes;
    private final SourceStreamRepository streams;
    private final CurrentUserContext users;
    private final SourceSchemaCheck schema;
    private final SourceIdentityProperties properties;
    private final MqttRoutingValidator mqttTopics;
    @Qualifier("iotLabClock")
    private final Clock iotLabClock;
    private final MqttSoilRepository soil;

    public SourceRegistryService(SourceProviderRepository providers, SourceNodeRepository nodes,
            SourceStreamRepository streams, CurrentUserContext users, SourceSchemaCheck schema,
            SourceIdentityProperties properties, MqttRoutingValidator mqttTopics, Clock iotLabClock) {
        this(providers, nodes, streams, users, schema, properties, mqttTopics, iotLabClock, null);
    }

    @Autowired
    public SourceRegistryService(SourceProviderRepository providers, SourceNodeRepository nodes,
            SourceStreamRepository streams, CurrentUserContext users, SourceSchemaCheck schema,
            SourceIdentityProperties properties, MqttRoutingValidator mqttTopics,
            @Qualifier("iotLabClock") Clock iotLabClock, MqttSoilRepository soil) {
        this.providers = providers;
        this.nodes = nodes;
        this.streams = streams;
        this.users = users;
        this.schema = schema;
        this.properties = properties;
        this.mqttTopics = mqttTopics;
        this.iotLabClock = iotLabClock;
        this.soil = soil;
    }


    private void admin() {
        if (users.getCurrentUser().role() != Role.ADMIN) {
            throw new ForbiddenException();
        }
        if (!properties.metadataEnabled()) {
            throw new SourceIdentityException(HttpStatus.SERVICE_UNAVAILABLE, "SOURCE_METADATA_DISABLED");
        }
        schema.requireExpanded();
    }

    static void identifier(String s, int max) {
        if (s == null || s.isBlank() || s.length() > max
                || s.codePoints().anyMatch(c -> Character.isISOControl(c) || c >= 0xD800 && c <= 0xDFFF)) {
            throw new SourceIdentityException(HttpStatus.BAD_REQUEST, "SOURCE_IDENTIFIER_INVALID");
        }
    }

    public SourceDtos.ProviderResponse createProvider(SourceDtos.ProviderRequest r) {
        admin();
        identifier(r.code(), 64);
        identifier(r.configRef(), 128);
        if (!Set.of("IOTLAB_HTTP", "MQTT").contains(r.adapterKind())) {
            throw new SourceIdentityException(HttpStatus.BAD_REQUEST, "SOURCE_ADAPTER_INVALID");
        }
        var p = new SourceProvider();
        p.setCode(r.code());
        p.setAdapterKind(r.adapterKind());
        p.setConfigRef(r.configRef());
        p.setDisplayName(r.displayName());
        p.setCreatedAt(iotLabClock.instant());
        return SourceDtos.dto(providers.saveAndFlush(p));
    }

    public SourceDtos.NodeResponse createNode(SourceDtos.NodeRequest r) {
        admin();
        identifier(r.externalId(), 255);
        var p = provider(r.providerId());
        if (!Set.of("STATION", "DEVICE").contains(r.kind())
                || p.getAdapterKind().equals("IOTLAB_HTTP") && !r.kind().equals("STATION")) {
            throw new SourceIdentityException(HttpStatus.BAD_REQUEST, "SOURCE_NODE_KIND_INVALID");
        }
        var n = new SourceNode();
        n.setProviderId(p.getId());
        n.setKind(r.kind());
        n.setExternalId(r.externalId());
        n.setDisplayName(r.displayName());
        n.setCreatedAt(iotLabClock.instant());
        return SourceDtos.dto(nodes.saveAndFlush(n));
    }

    public SourceDtos.StreamResponse createStream(SourceDtos.StreamRequest r) {
        return createStream(r, null, false);
    }

    public SourceDtos.StreamResponse createReceiptedStream(SourceDtos.StreamRequest r, String requestedBasis) {
        return createStream(r, requestedBasis, true);
    }

    public String dataBasis(long stream) { return mqttTopics.basis(stream); }

    private SourceDtos.StreamResponse createStream(SourceDtos.StreamRequest r, String requestedBasis,
            boolean receipted) {
        admin();
        identifier(r.externalId(), 255);
        var p = provider(r.providerId());
        if (p.getAdapterKind().equals("IOTLAB_HTTP")
                && streams.existsByProviderIdAndExternalId(p.getId(), r.externalId())) {
            throw SourceIdentityException.conflict("SOURCE_IOTLAB_STREAM_ADDRESS_AMBIGUOUS");
        }
        String namespace;
        if (r.nodeId() != null) {
            var n = nodes.findById(r.nodeId())
                    .orElseThrow(() -> new ResourceNotFoundException("Source node not found"));
            if (!p.getId().equals(n.getProviderId()) || n.getRetiredAt() != null) {
                throw SourceIdentityException.conflict("SOURCE_NODE_PROVIDER_MISMATCH");
            }
            namespace = "NODE:" + n.getId();
        } else {
            if (!p.getAdapterKind().equals("MQTT")) {
                throw SourceIdentityException.conflict("SOURCE_STATION_REQUIRED");
            }
            String[] levels = r.topic() == null ? new String[0] : r.topic().split("/", -1);
            topic(mqttTopics, r.topic(), levels.length == 3 ? levels[1] : null);
            namespace = "TOPIC:" + r.topic();
            if (namespace.length() > 1024) {
                throw new SourceIdentityException(HttpStatus.BAD_REQUEST, "SOURCE_TOPIC_TOO_LONG");
            }
        }
        if (r.sensorType() == null) {
            throw new SourceIdentityException(HttpStatus.BAD_REQUEST, "SOURCE_TYPE_REQUIRED");
        }

        boolean topicMqtt = p.getAdapterKind().equals("MQTT") && r.nodeId() == null;
        if (requestedBasis != null && (!topicMqtt || !"legacy-mqtt".equals(p.getConfigRef())
                || !Set.of("SYNTHETIC_TEST", "UNVERIFIED_TELEMETRY").contains(requestedBasis))) {
            throw new SourceIdentityException(HttpStatus.BAD_REQUEST, "ZS_REQUEST_INVALID");
        }
        if (requestedBasis != null && !mqttTopics.soilEnabled()) {
            throw new MqttSoilFailure(503, "MS_DISABLED");
        }
        if (soil != null && soil.expanded() && receipted && topicMqtt && "legacy-mqtt".equals(p.getConfigRef())) {
            String basis = requestedBasis == null ? "UNVERIFIED_TELEMETRY" : requestedBasis;
            long id = soil.register(p.getId(), null, namespace, r.externalId(), r.sensorType(),
                    iotLabClock.instant(), basis);
            return SourceDtos.dto(streams.findById(id).orElseThrow());
        }
        var s = new SourceStream();
        s.setProviderId(p.getId());
        s.setNodeId(r.nodeId());
        s.setExternalNamespace(namespace);
        s.setExternalId(r.externalId());
        s.setSensorType(r.sensorType());
        s.setCreatedAt(iotLabClock.instant());
        return SourceDtos.dto(streams.saveAndFlush(s));
    }

    private SourceProvider provider(Long id) {
        var p = providers.findById(id).orElseThrow(() -> new ResourceNotFoundException("Source provider not found"));
        if (p.getRetiredAt() != null) {
            throw SourceIdentityException.conflict("SOURCE_PROVIDER_RETIRED");
        }
        return p;
    }

    static void topic(MqttRoutingValidator contract, String topic, String zone) {
        identifier(topic, 1024);
        var rejected = contract.rejection(topic, zone);
        if (rejected == Rejection.TOPIC_ZONE_MISMATCH) {
            throw SourceIdentityException.conflict("SOURCE_TOPIC_ZONE_MISMATCH");
        }
        if (rejected != null) {
            throw new SourceIdentityException(HttpStatus.BAD_REQUEST, "SOURCE_TOPIC_INVALID");
        }
    }
}
