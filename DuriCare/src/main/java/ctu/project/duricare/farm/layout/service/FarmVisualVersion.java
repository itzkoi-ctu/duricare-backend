package ctu.project.duricare.farm.layout.service;

import java.util.regex.Pattern;

import ctu.project.duricare.farm.layout.exception.FarmVisualFailure;

/** New layout versions only. Existing source-assignment wire types are unchanged. */
public final class FarmVisualVersion {
    private static final Pattern DECIMAL = Pattern.compile("0|[1-9][0-9]{0,18}");

    private FarmVisualVersion() {
    }

    public static long parse(String token) {
        if (token == null || !DECIMAL.matcher(token).matches()) {
            throw invalid();
        }
        try {
            return Long.parseLong(token);
        } catch (NumberFormatException overflow) {
            throw invalid();
        }
    }

    public static String wire(long version) {
        if (version < 0) {
            throw invalid();
        }
        return Long.toString(version);
    }

    /** Call only for a new operation, after receipt replay and version comparison. */
    public static long successor(long version) {
        if (version < 0) {
            throw invalid();
        }
        if (version == Long.MAX_VALUE) {
            throw new FarmVisualFailure(409, "FV_VERSION_EXHAUSTED");
        }
        return Math.addExact(version, 1L);
    }

    private static FarmVisualFailure invalid() {
        return FarmVisualFailure.invalid("FV_VERSION_INVALID");
    }
}
