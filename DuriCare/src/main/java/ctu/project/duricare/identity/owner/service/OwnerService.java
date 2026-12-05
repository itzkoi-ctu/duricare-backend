package ctu.project.duricare.identity.owner.service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Locale;

import jakarta.validation.Validator;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import ctu.project.duricare.farm.repository.FarmRepository;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.owner.dto.OwnerDtos.CreateRequest;
import ctu.project.duricare.identity.owner.dto.OwnerDtos.EventPage;
import ctu.project.duricare.identity.owner.dto.OwnerDtos.EventResponse;
import ctu.project.duricare.identity.owner.dto.OwnerDtos.OwnerPage;
import ctu.project.duricare.identity.owner.dto.OwnerDtos.OwnerResponse;
import ctu.project.duricare.identity.owner.dto.OwnerDtos.StatusRequest;
import ctu.project.duricare.identity.owner.entity.OwnerAccountAudit;
import ctu.project.duricare.identity.owner.repository.OwnerAccountAuditRepository;
import ctu.project.duricare.identity.repository.RefreshTokenRepository;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.platform.exception.ResourceNotFoundException;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OwnerService implements IOwnerService {
    private final UserRepository users;
    private final FarmRepository farms;
    private final OwnerAccountAuditRepository audits;
    private final RefreshTokenRepository tokens;
    private final CurrentUserContext current;
    private final PasswordEncoder passwords;
    private final Validator validator;

    private User admin() {
        var identity = current.getCurrentUser();
        if (identity.systemInvocation() || identity.role() != Role.ADMIN) {
            throw new ForbiddenException();
        }
        return users.findByEmail(identity.email())
                .filter(u -> u.isEnabled() && u.getRole() == Role.ADMIN && u.getFarmId() == null)
                .orElseThrow(ForbiddenException::new);
    }
    private void valid(Object request) {
        if (request == null || !validator.validate(request).isEmpty()) {
            throw bad("Invalid OWNER request");
        }
    }
    private User owner(Long id) {
        if (id == null || id <= 0) {
            throw new ResourceNotFoundException("OWNER not found");
        }
        var user = users.findByIdAndRole(id, Role.OWNER)
                .orElseThrow(() -> new ResourceNotFoundException("OWNER not found"));
        current.assertFarmAccess(user.getFarmId());
        return user;
    }
    private PageRequest page(int page, int size, String time) {
        if (page < 0 || size < 1 || size > 100) {
            throw bad("Invalid page or size");
        }
        return PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, time, "id"));
    }
    @Override
    @Transactional
    public OwnerResponse create(CreateRequest request) {
        return createInternal(request, null);
    }
    /** Internal keyed bridge: the caller encoded the password before opening the shared transaction. */
    @Transactional
    public OwnerResponse createPrepared(CreateRequest request, String encodedPassword) {
        if (encodedPassword == null || !encodedPassword.matches("\\$2[aby]\\$[0-9]{2}\\$[./A-Za-z0-9]{53}")) {
            throw new IllegalArgumentException("Invalid prepared credential");
        }
        return createInternal(request, encodedPassword);
    }
    private OwnerResponse createInternal(CreateRequest request, String encodedPassword) {
        User actor = admin();
        if (request == null) {
            throw bad("Invalid OWNER request");
        }
        var normalized = new CreateRequest(
                request.email() == null ? null : request.email().strip().toLowerCase(Locale.ROOT),
                request.initialPassword(), request.farmId());
        valid(normalized);
        if (normalized.initialPassword().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw bad("Password exceeds BCrypt byte limit");
        }
        current.assertFarmAccess(normalized.farmId());
        var farm = farms.findById(normalized.farmId())
                .orElseThrow(() -> new ResourceNotFoundException("Farm not found"));
        if (users.findByEmail(normalized.email()).isPresent()) {
            throw conflict("Email already exists");
        }
        var user = new User();
        user.setEmail(normalized.email());
        user.setRole(Role.OWNER);
        user.setFarm(farm);
        user.setPasswordHash(
                encodedPassword == null ? passwords.encode(normalized.initialPassword()) : encodedPassword);
        users.saveAndFlush(user);
        audit(actor, user, "CREATE", "Account created by administrator", null, null);
        return dto(user);
    }
    @Override
    public OwnerResponse get(Long id) {
        admin();
        return dto(owner(id));
    }
    @Override
    public OwnerPage list(int number, int size, Long farmId, Boolean enabled) {
        admin();
        var paging = page(number, size, "createdAt");
        if (farmId != null && farmId <= 0) {
            throw bad("Invalid farm ID");
        }
        var result = users.findOwners(farmId, enabled, paging);
        return new OwnerPage(result.map(this::dto).getContent(), number, size, result.getTotalElements(),
                result.getTotalPages());
    }
    @Override
    @Transactional
    public OwnerResponse status(Long id, StatusRequest request) {
        User actor = admin();
        valid(request);
        if (id == null || id <= 0) {
            throw new ResourceNotFoundException("OWNER not found");
        }
        var user = users.findByIdForUpdate(id).filter(u -> u.getRole() == Role.OWNER)
                .orElseThrow(() -> new ResourceNotFoundException("OWNER not found"));
        current.assertFarmAccess(user.getFarmId());
        if (user.getOwnerAuthVersion() != request.version()) {
            throw conflict("OWNER changed; reload before retrying");
        }
        if (user.isEnabled() == request.enabled()) {
            return dto(user);
        }
        if (user.getOwnerAuthVersion() == Long.MAX_VALUE) {
            throw conflict("OWNER version exhausted");
        }
        long beforeVersion = user.getOwnerAuthVersion();
        boolean before = user.isEnabled();
        user.setOwnerAuthVersion(beforeVersion + 1);
        user.setEnabled(request.enabled());
        if (!request.enabled()) {
            tokens.revokeUser(id);
        }
        users.flush();
        audit(actor, user, request.enabled() ? "ENABLE" : "DISABLE", request.reason().strip(), before, beforeVersion);
        users.flush();
        return dto(user);
    }
    @Override
    public EventPage events(Long id, int number, int size) {
        admin();
        owner(id);
        var paging = page(number, size, "occurredAt");
        var result = audits.findByOwnerUserId(id, paging);
        return new EventPage(
                result.map(a -> new EventResponse(a.getId(), a.getOwnerUserId(), a.getActorUserId(), a.getAction(),
                        a.getReason(), a.getFromEnabled(), a.isToEnabled(), a.getFromVersion(), a.getVersion(),
                        a.getOccurredAt())).getContent(),
                number, size, result.getTotalElements(), result.getTotalPages());
    }
    private void audit(User actor, User user, String action, String reason, Boolean before, Long beforeVersion) {
        var a = new OwnerAccountAudit();
        a.setOwnerUserId(user.getId());
        a.setActorUserId(actor.getId());
        a.setAction(action);
        a.setReason(reason);
        a.setFromEnabled(before);
        a.setToEnabled(user.isEnabled());
        a.setFromVersion(beforeVersion);
        a.setVersion(user.getOwnerAuthVersion());
        a.setOccurredAt(Instant.now());
        audits.save(a);
    }
    private OwnerResponse dto(User u) {
        current.assertFarmAccess(u.getFarmId());
        return new OwnerResponse(u.getId(), u.getEmail(), u.getRole().name(), u.getFarmId(), u.getFarm().getName(),
                u.isEnabled(), u.getCreatedAt(), u.getOwnerAuthVersion());
    }
    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
