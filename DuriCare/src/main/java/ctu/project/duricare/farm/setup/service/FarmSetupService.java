package ctu.project.duricare.farm.setup.service;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Supplier;

import jakarta.validation.Validator;

import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.farm.dto.FarmRequest;
import ctu.project.duricare.farm.dto.FarmResponse;
import ctu.project.duricare.farm.service.IFarmService;
import ctu.project.duricare.farm.setup.exception.FarmSetupFailure;
import ctu.project.duricare.farm.setup.repository.FarmSetupCatalog;
import ctu.project.duricare.farm.setup.repository.FarmSetupDatabase;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.owner.dto.OwnerDtos;
import ctu.project.duricare.identity.owner.service.IOwnerService;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.platform.exception.ResourceNotFoundException;

@Service
@RequiredArgsConstructor
public final class FarmSetupService implements IFarmSetupService {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final FarmSetupDatabase db;
    private final FarmSetupCatalog catalog;
    private final CurrentUserContext current;
    private final IFarmService farms;
    private final IOwnerService owners;
    private final PasswordEncoder passwords;
    private final Validator validator;
    private record Stored(String hash, Receipt receipt) {
    }

    private long actor() {
        var identity = current.getCurrentUser();
        if (identity.systemInvocation() || identity.role() != Role.ADMIN || identity.farmId() != null) {
            throw new ForbiddenException();
        }
        var ids = db.jdbc.queryForList(
                "SELECT id FROM " + db.app("app_user")
                        + " WHERE email=? AND role='ADMIN' AND farm_id IS NULL AND enabled",
                Long.class, identity.email());
        if (ids.size() != 1) {
            throw new ForbiddenException();
        }
        return ids.get(0);
    }
    private void lockedActor(long actor) {
        String email = current.getCurrentUser().email();
        var ids = db.jdbc.queryForList(
                "SELECT id FROM " + db.app("app_user")
                        + " WHERE id=? AND email=? AND role='ADMIN' AND farm_id IS NULL AND enabled FOR SHARE",
                Long.class, actor, email);
        if (ids.size() != 1) {
            throw new ForbiddenException();
        }
    }
    @Override
    public Applied createFarm(UUID operation, FarmRequest request) {
        var normalized = FarmSetupRules.normalize(request);
        long actor = db.transaction(true, this::actor);
        return apply(actor, operation, "FARM_CREATE",
                FarmSetupRules.hash(FarmSetupRules.farmCanonical(actor, normalized)), null,
                () -> farms.create(normalized));
    }
    @Override
    public Applied createOwner(UUID operation, OwnerDtos.CreateRequest request) {
        long actor = db.transaction(true, this::actor);
        if (request == null || !validator.validate(request).isEmpty()
                || request.initialPassword().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw FarmSetupFailure.invalid("$request", "INVALID_OWNER_REQUEST");
        }
        String hash = FarmSetupRules.hash(FarmSetupRules.ownerCanonical(actor, request.email(), request.farmId()));
        // No surrounding transaction here: BCrypt never occupies a DB transaction during encoding.
        String encoded = passwords.encode(request.initialPassword());
        return apply(actor, operation, "OWNER_CREATE", hash, request, () -> owners.createPrepared(request, encoded));
    }
    private Applied apply(long actor, UUID operation, String kind, String hash, OwnerDtos.CreateRequest owner,
            Supplier<?> create) {
        FarmSetupRules.operation(operation == null ? null : operation.toString());
        return db.transaction(false, () -> {
            catalog.requireReady();
            // Separate SQL statements: SELECT receipt must obtain a fresh READ COMMITTED snapshot after waiting.
            db.jdbc.queryForObject("SELECT pg_advisory_xact_lock(?)", Object.class,
                    FarmSetupRules.lock(actor, operation));
            lockedActor(actor);
            var previous = stored(actor, operation);
            if (previous != null) {
                if (!previous.hash().equals(hash) || !previous.receipt().kind().equals(kind)) {
                    throw new FarmSetupFailure(409, "FS_OPERATION_REUSED");
                }
                if (owner != null) {
                    var hashes = db.jdbc.queryForList(
                            "SELECT password_hash FROM " + db.app("app_user")
                                    + " WHERE id=? AND role='OWNER' FOR SHARE",
                            String.class, previous.receipt().resourceId());
                    if (hashes.size() != 1 || !passwords.matches(owner.initialPassword(), hashes.get(0))) {
                        throw new FarmSetupFailure(409, "FS_REPLAY_CREDENTIALS_MISMATCH");
                    }
                }
                return new Applied(previous.receipt(), true);
            }
            if (owner != null && db.jdbc.queryForList("SELECT id FROM " + db.app("farm") + " WHERE id=? FOR KEY SHARE",
                    Long.class, owner.farmId()).isEmpty()) {
                throw new ResourceNotFoundException("Farm not found");
            }
            Object resource = create.get();
            long id, farm;
            if (resource instanceof FarmResponse f) {
                id = f.id();
                farm = f.id();
            } else {
                var o = (OwnerDtos.OwnerResponse) resource;
                id = o.id();
                farm = o.farmId();
            }
            Instant at = db.jdbc.queryForObject("SELECT clock_timestamp()", Timestamp.class).toInstant();
            var receipt = new Receipt(FarmSetupRules.CONTRACT, operation, kind, "APPLIED_SNAPSHOT", id, farm, at,
                    JSON.readTree(JSON.writeValueAsBytes(resource)), path(kind, id));
            if (JSON.writeValueAsBytes(receipt).length > 16384) {
                throw new FarmSetupFailure(503, "FS_STORE_UNAVAILABLE");
            }
            db.jdbc.update("INSERT INTO " + db.receipts()
                    + "(actor_id,operation_id,kind,contract_version,request_sha256,resource_id,farm_id,applied_at,resource_snapshot) VALUES(?,?,?,?,?,?,?,?,?::jsonb)",
                    actor, operation, kind, FarmSetupRules.CONTRACT, hash, id, farm, Timestamp.from(at),
                    JSON.writeValueAsString(receipt.resource()));
            return new Applied(receipt, false);
        });
    }
    @Override
    public Receipt operation(UUID operation) {
        long actor = db.transaction(true, this::actor);
        return db.transaction(true, () -> {
            catalog.requireReady();
            if (actor() != actor) {
                throw new ForbiddenException();
            }
            var result = stored(actor, operation);
            if (result == null) {
                throw new FarmSetupFailure(404, "FS_OPERATION_NOT_FOUND");
            }
            return result.receipt();
        });
    }
    private Stored stored(long actor, UUID operation) {
        var rows = db.jdbc.query(
                "SELECT request_sha256,kind,resource_id,farm_id,applied_at,resource_snapshot::text FROM "
                        + db.receipts() + " WHERE actor_id=? AND operation_id=?",
                (r, n) -> new Stored(r.getString(1),
                        new Receipt(FarmSetupRules.CONTRACT, operation, r.getString(2), "APPLIED_SNAPSHOT",
                                r.getLong(3), r.getLong(4), r.getTimestamp(5).toInstant(),
                                JSON.readTree(r.getString(6)), path(r.getString(2), r.getLong(3)))),
                actor, operation);
        return rows.isEmpty() ? null : rows.get(0);
    }
    private static String path(String kind, long id) {
        return (kind.equals("FARM_CREATE") ? "/api/farms/" : "/api/admin/owners/") + id;
    }
}
