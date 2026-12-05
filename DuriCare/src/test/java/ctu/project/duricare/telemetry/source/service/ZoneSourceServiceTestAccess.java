package ctu.project.duricare.telemetry.source.service;

import java.util.LinkedHashMap;

public final class ZoneSourceServiceTestAccess {
    private ZoneSourceServiceTestAccess() {
    }
    public static void ready(ZoneSourceService service) {
        service.ready();
    }
    public static String text(ZoneSourceCodec.Command command, String key) {
        return command.text(key);
    }
    public static LinkedHashMap<String, Object> map(Object... values) {
        return ZoneSourceService.map(values);
    }
}
