package ctu.project.duricare.farm.layout.service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.farm.dto.ZoneResponse;
import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.farm.layout.config.FarmVisualSettings;
import ctu.project.duricare.farm.layout.dto.FarmVisualDtos;
import ctu.project.duricare.farm.layout.exception.FarmVisualFailure;
import ctu.project.duricare.farm.layout.repository.FarmVisualCatalog;
import ctu.project.duricare.farm.layout.repository.FarmVisualDatabase;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.platform.exception.ResourceNotFoundException;

@Service
public final class FarmVisualLayoutService implements IFarmVisualLayoutService {
    private static final String CONTRACT = "FARM-VIS-001-v1";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final FarmVisualDatabase db;
    private final FarmVisualSettings settings;
    private final FarmVisualCatalog catalog;
    private final CurrentUserContext users;
    public FarmVisualLayoutService(FarmVisualDatabase db, FarmVisualSettings settings, FarmVisualCatalog catalog,
            CurrentUserContext users) {
        this.db = db;
        this.settings = settings;
        this.catalog = catalog;
        this.users = users;
    }
    @Override
    public void authorizeRead(long farmId) {
        users.assertFarmAccess(farmId);
        if (farmId <= 0) {
            throw FarmVisualFailure.invalid("FV_REQUEST_INVALID");
        }
        settings.requireEnabled();
        catalog.requireReady();
    }
    @Override
    public void authorizeWrite(long farmId) {
        if (users.getCurrentUser().role() != Role.ADMIN) {
            throw new ForbiddenException();
        }
        authorizeRead(farmId);
    }
    private FarmVisualDtos.Farm farm(long id, boolean lock) {
        var found = db.jdbc().query(
                "SELECT id,name FROM " + db.table("farm") + " WHERE id=?" + (lock ? " FOR UPDATE" : ""),
                (rs, n) -> new FarmVisualDtos.Farm(rs.getLong(1), rs.getString(2)), id);
        if (found.isEmpty()) {
            throw new ResourceNotFoundException("Farm not found");
        }
        return found.get(0);
    }
    private Map<Long, String> zoneCodes(long id, boolean lock) {
        var result = new LinkedHashMap<Long, String>();
        db.jdbc()
                .query("SELECT id,code FROM " + db.table("zone") + " WHERE farm_id=? ORDER BY id LIMIT 201"
                        + (lock ? " FOR SHARE" : ""),
                        (RowCallbackHandler) rs -> result.put(rs.getLong(1), rs.getString(2)), id);
        if (result.size() > 200) {
            throw new FarmVisualFailure(422, "FV_FARM_ZONE_LIMIT");
        }
        return result;
    }
    private record Head(long version, Instant time, long actor, UUID operation,
            List<FarmVisualLayoutRules.Placement> items) {
    }
    private Head head(long farmId) {
        var rows = db.jdbc()
                .query("SELECT version,updated_at,updated_by,last_operation_id,items::text FROM "
                        + db.table("farm_visual_layout") + " WHERE farm_id=?",
                        (rs, n) -> new Head(rs.getLong(1), rs.getTimestamp(2).toInstant(), rs.getLong(3),
                                rs.getObject(4, UUID.class), items(rs.getString(5))),
                        farmId);
        return rows.isEmpty() ? null : rows.get(0);
    }
    private static List<FarmVisualLayoutRules.Placement> items(String json) {
        return List.of(JSON.readValue(json, FarmVisualLayoutRules.Placement[].class));
    }
    private FarmVisualDtos.Receipt receipt(long farmId, UUID operation) {
        var rows = db.jdbc()
                .query("SELECT request_sha256,actor_id,applied_version,applied_at,applied_items::text FROM "
                        + db.table("farm_visual_layout_operation") + " WHERE farm_id=? AND operation_id=?",
                        (rs, n) -> new FarmVisualDtos.Receipt(CONTRACT, farmId, farmId, operation, rs.getString(1),
                                rs.getLong(2), FarmVisualVersion.wire(rs.getLong(3)), rs.getTimestamp(4).toInstant(),
                                "APPLIED_SNAPSHOT", items(rs.getString(5))),
                        farmId, operation);
        return rows.isEmpty() ? null : rows.get(0);
    }
    @Override
    public FarmVisualDtos.Layout read(long farmId) {
        authorizeRead(farmId);
        return db.transaction(true, () -> {
            var farm = farm(farmId, false);
            var codes = zoneCodes(farmId, false);
            var head = head(farmId);
            var zones = db.jdbc()
                    .query("SELECT z.id,z.code,z.name,z.area,z.soil_type,t.id,t.growth_stage FROM "
                            + db.table("zone") + " z LEFT JOIN LATERAL (SELECT id,growth_stage FROM " + db.table("tree")
                            + " WHERE zone_id=z.id LIMIT 1) t ON true WHERE z.farm_id=? ORDER BY z.id LIMIT 201",
                            (rs, n) -> new ZoneResponse(rs.getLong(1), farmId, farm.name(), rs.getString(2),
                                    rs.getString(3), rs.getObject(4, Double.class), rs.getString(5),
                                    rs.getObject(6, Long.class),
                                    rs.getString(7) == null ? null : GrowthStage.valueOf(rs.getString(7))),
                            farmId);
            var saved = head == null ? List.<FarmVisualLayoutRules.Placement>of() : head.items();
            var visible = saved.stream().filter(p -> codes.containsKey(p.zoneId()))
                    .sorted(Comparator.comparingInt(FarmVisualLayoutRules.Placement::zIndex)
                            .thenComparingLong(FarmVisualLayoutRules.Placement::zoneId))
                    .toList();
            var placed = new HashSet<Long>();
            visible.forEach(p -> placed.add(p.zoneId()));
            return new FarmVisualDtos.Layout(CONTRACT, farmId, farm, head != null,
                    FarmVisualVersion.wire(head == null ? 0 : head.version()), head == null ? null : head.time(),
                    head == null ? null : head.actor(), head == null ? null : head.operation(),
                    new FarmVisualDtos.Coordinates("RELATIVE_GRID", 10000, 0.01), null,
                    FarmVisualLayoutRules.catalogHash(farmId, codes), zones, visible,
                    codes.keySet().stream().filter(z -> !placed.contains(z)).toList(), saved.size() - visible.size(),
                    new FarmVisualDtos.EditPolicy("COORDINATION_REQUIRED", "COORDINATION_REQUIRED"));
        });
    }
    @Override
    public FarmVisualDtos.Receipt operation(long farmId, UUID operationId) {
        authorizeWrite(farmId);
        return db.transaction(true, () -> {
            farm(farmId, false);
            var receipt = receipt(farmId, operationId);
            if (receipt == null) {
                throw new FarmVisualFailure(404, "FV_OPERATION_NOT_FOUND");
            }
            return receipt;
        });
    }
    @Override
    public FarmVisualDtos.Receipt save(long farmId, FarmVisualLayoutRules.Save request) {
        authorizeWrite(farmId);
        var identity = users.getCurrentUser();
        return db.transaction(false, () -> {
            farm(farmId, true);
            var actors = db.jdbc().queryForList(
                    "SELECT id FROM " + db.table("app_user") + " WHERE email=? AND enabled=true AND role='ADMIN'",
                    Long.class, identity.email());
            if (actors.size() != 1) {
                throw new ForbiddenException();
            }
            long actor = actors.get(0);
            String hash = FarmVisualLayoutRules.requestHash(farmId, actor, request);
            var old = receipt(farmId, request.operationId());
            if (old != null) {
                if (old.actorId() != actor || !old.requestSha256().equals(hash)) {
                    throw new FarmVisualFailure(409, "FV_OPERATION_REUSED");
                }
                return old;
            }
            var codes = zoneCodes(farmId, true);
            var head = head(farmId);
            long version = head == null ? 0 : head.version();
            if (version != FarmVisualVersion.parse(request.expectedVersion())) {
                throw new FarmVisualFailure(409, "FV_LAYOUT_VERSION");
            }
            if (!FarmVisualLayoutRules.catalogHash(farmId, codes).equals(request.expectedZoneCatalogHash())) {
                throw new FarmVisualFailure(409, "FV_ZONE_CATALOG_CHANGED");
            }
            for (var item : request.items()) {
                if (!codes.containsKey(item.zoneId())) {
                    Integer count = db.jdbc().queryForObject("SELECT count(*) FROM " + db.table("zone") + " WHERE id=?",
                            Integer.class, item.zoneId());
                    throw new FarmVisualFailure(409,
                            count != null && count == 1 ? "FV_ZONE_OUTSIDE_FARM" : "FV_ZONE_NOT_FOUND");
                }
            }
            long next = FarmVisualVersion.successor(version);
            Instant at = db.jdbc().queryForObject("SELECT clock_timestamp()", Timestamp.class).toInstant();
            String json = JSON.writeValueAsString(request.items());
            if (head == null) {
                db.jdbc().update("INSERT INTO " + db.table("farm_visual_layout")
                        + "(farm_id,version,items,updated_at,updated_by,last_operation_id) VALUES (?,?,?::jsonb,?,?,?)",
                        farmId, next, json, Timestamp.from(at), actor, request.operationId());
            } else {
                db.jdbc().update("UPDATE " + db.table("farm_visual_layout")
                        + " SET version=?,items=?::jsonb,updated_at=?,updated_by=?,last_operation_id=? WHERE farm_id=?",
                        next, json, Timestamp.from(at), actor, request.operationId(), farmId);
            }
            db.jdbc().update("INSERT INTO " + db.table("farm_visual_layout_operation")
                    + "(farm_id,operation_id,actor_id,request_sha256,applied_version,applied_at,applied_items) VALUES (?,?,?,?,?,?,?::jsonb)",
                    farmId, request.operationId(), actor, hash, next, Timestamp.from(at), json);
            return receipt(farmId, request.operationId());
        });
    }
}
