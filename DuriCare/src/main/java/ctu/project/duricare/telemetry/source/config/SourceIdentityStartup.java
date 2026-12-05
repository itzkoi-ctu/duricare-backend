package ctu.project.duricare.telemetry.source.config;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.stereotype.Component;

import ctu.project.duricare.telemetry.source.repository.SourceSchemaCheck;

/**
 * Expansion image: fail closed on accidental production scoped activation. No DDL or network calls.
 */
@Component
@RequiredArgsConstructor
public class SourceIdentityStartup implements SmartInitializingSingleton {
    private final SourceIdentityProperties properties;
    private final SourceSchemaCheck schema;

    @Override
    public void afterSingletonsInstantiated() {
        if (properties.scopedWriterEnabled()) {
            throw new IllegalStateException("SOURCE_SCOPED_RELEASE_REQUIRES_REVIEWED_SQL_OWNED_HIBERNATE_IMAGE");
        }
        if (properties.metadataEnabled()) {
            schema.requireExpanded();
        }
    }
}
