package iot004.fixture;

import jakarta.persistence.*;

/**
 * Minimal real mapped expansion column, without unrelated application relationships.
 */
@Entity
@Table(name = "sensor_reading")
public class SchemaProbeReading {
    @Id
    private Long id;
    private Long sourceStreamId;
}
