package ctu.project.DuriCare.device.source;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * No SQL is run automatically. Metadata and the scoped writer require separate explicit gates.
 */
@Component
public record SourceIdentityProperties(boolean metadataEnabled, boolean scopedWriterEnabled) {
    public SourceIdentityProperties(@Value("${source-identity.metadata-enabled:false}") boolean metadataEnabled,
                                    @Value("${source-identity.scoped-writer-enabled:false}") boolean scopedWriterEnabled) {
        if (scopedWriterEnabled && !metadataEnabled)
            throw new IllegalArgumentException("SOURCE_IDENTITY_METADATA_REQUIRED");
        this.metadataEnabled = metadataEnabled;
        this.scopedWriterEnabled = scopedWriterEnabled;
    }
}
