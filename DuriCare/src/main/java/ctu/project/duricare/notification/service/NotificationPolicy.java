package ctu.project.duricare.notification.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import org.springframework.dao.DataAccessException;

import ctu.project.duricare.notification.config.NotificationProperties;
import ctu.project.duricare.notification.exception.NotificationFailure;
import ctu.project.duricare.notification.repository.NotificationRepository;

public final class NotificationPolicy {
    private final NotificationProperties properties;
    private final NotificationRepository repository;
    private volatile boolean ready;

    public NotificationPolicy(NotificationProperties properties, NotificationRepository repository) {
        this.properties = properties;
        this.repository = repository;
    }

    public void initialize() {
        if (!properties.enabled()) {
            return;
        }
        if (!properties.botUsername().matches("[A-Za-z0-9_]{5,32}")
                || !properties.webhookSecret().matches("[A-Za-z0-9_-]{32,256}")) {
            throw new NotificationFailure(503, "NF_SCHEMA_NOT_READY");
        }
        try {
            repository.requireSchema();
            ready = true;
        } catch (DataAccessException unavailable) {
            throw new NotificationFailure(503, "NF_SCHEMA_NOT_READY");
        }
    }

    public boolean enabled() {
        return properties.enabled();
    }

    public void requireReady() {
        if (!enabled()) {
            throw new NotificationFailure(503, "NF_DISABLED");
        }
        if (!ready) {
            throw new NotificationFailure(503, "NF_SCHEMA_NOT_READY");
        }
    }

    public void authenticateWebhook(String header) {
        String secret = properties.webhookSecret();
        if (header == null || header.length() > 256 || secret.length() < 32 || !MessageDigest
                .isEqual(secret.getBytes(StandardCharsets.UTF_8), header.getBytes(StandardCharsets.UTF_8))) {
            throw new NotificationFailure(403, "forbidden");
        }
    }
}
