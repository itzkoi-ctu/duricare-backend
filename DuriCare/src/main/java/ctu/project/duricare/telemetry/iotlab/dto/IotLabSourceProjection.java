package ctu.project.duricare.telemetry.iotlab.dto;

import java.util.Objects;

import org.springframework.http.HttpStatus;

import ctu.project.duricare.telemetry.iotlab.entity.IotLabStreamMapping;
import ctu.project.duricare.telemetry.source.entity.SourceAssignment;
import ctu.project.duricare.telemetry.source.exception.SourceIdentityException;

/**
 * Provider sensor metadata only; never DuriCare's internal logical Sensor ID.
 */
public final class IotLabSourceProjection {
    private IotLabSourceProjection() {
    }

    public static Long expectedSensorId(String externalId) {
        if (externalId == null) {
            return null;
        }
        if (!externalId.matches("[1-9][0-9]{0,18}")) {
            throw invalid();
        }
        try {
            return Long.valueOf(externalId);
        } catch (NumberFormatException overflow) {
            throw invalid();
        }
    }

    private static SourceIdentityException invalid() {
        return new SourceIdentityException(HttpStatus.BAD_REQUEST, "SOURCE_EXPECTED_SENSOR_INVALID");
    }

    public static boolean matches(SourceAssignment assignment, IotLabStreamMapping mapping) {
        return Objects.equals(assignment.getExpectedUnit(), mapping.getExpectedUnit()) && Objects
                .equals(expectedSensorId(assignment.getExpectedExternalSensorId()), mapping.getExpectedSensorId());
    }
}
