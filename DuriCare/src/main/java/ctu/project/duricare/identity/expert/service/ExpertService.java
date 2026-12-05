package ctu.project.duricare.identity.expert.service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Locale;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.expert.dto.ExpertDtos.CreateRequest;
import ctu.project.duricare.identity.expert.dto.ExpertDtos.ProfilePage;
import ctu.project.duricare.identity.expert.dto.ExpertDtos.ProfileResponse;
import ctu.project.duricare.identity.expert.dto.ExpertDtos.TransitionRequest;
import ctu.project.duricare.identity.expert.entity.ExpertProfile;
import ctu.project.duricare.identity.expert.entity.ExpertStatusAudit;
import ctu.project.duricare.identity.expert.entity.VerificationStatus;
import ctu.project.duricare.identity.expert.repository.ExpertProfileRepository;
import ctu.project.duricare.identity.expert.repository.ExpertStatusAuditRepository;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.platform.exception.ResourceNotFoundException;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ExpertService implements IExpertService {
    private final UserRepository users;
    private final ExpertProfileRepository profiles;
    private final ExpertStatusAuditRepository audits;
    private final CurrentUserContext context;
    private final PasswordEncoder passwords;

    private User account(Role role) {
        var identity = context.getCurrentUser();
        if (identity.systemInvocation() || identity.role() != role) {
            throw new ForbiddenException();
        }
        return users.findByEmail(identity.email())
                .filter(u -> u.isEnabled() && u.getRole() == role && u.getFarmId() == null)
                .orElseThrow(ForbiddenException::new);
    }

    @Override
    @Transactional
    public ProfileResponse create(CreateRequest request) {
        account(Role.ADMIN);
        String email = request.email().strip().toLowerCase(Locale.ROOT);
        if (request.initialPassword().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password exceeds BCrypt byte limit");
        }
        if (users.findByEmail(email).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already exists");
        }
        var user = new User();
        user.setEmail(email);
        user.setPasswordHash(passwords.encode(request.initialPassword()));
        user.setRole(Role.EXPERT);
        user.setFarm(null);
        users.saveAndFlush(user);
        var profile = new ExpertProfile();
        profile.setUser(user);
        profile.setFullName(request.fullName().strip());
        profile.setAffiliation(request.affiliation() == null ? null : request.affiliation().strip());
        profile.setSpecialties(request.specialties().strip());
        return dto(profiles.saveAndFlush(profile));
    }

    @Override
    public ProfilePage list(int page, int size) {
        account(Role.ADMIN);
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid page/size (size 1..100)");
        }
        var result = profiles.findAll(PageRequest.of(page, size, Sort.by("id").descending()));
        return new ProfilePage(result.getContent().stream().map(this::dto).toList(), page, size,
                result.getTotalElements(), result.getTotalPages());
    }

    @Override
    public ProfileResponse get(Long id) {
        account(Role.ADMIN);
        return dto(profile(id));
    }

    @Override
    public ProfileResponse ownProfile() {
        User user = account(Role.EXPERT);
        return dto(profiles.findByUser_Id(user.getId()).orElseThrow(ForbiddenException::new));
    }

    private ExpertProfile profile(Long id) {
        return profiles.findById(id).orElseThrow(() -> new ResourceNotFoundException("Expert profile not found"));
    }

    @Override
    @Transactional
    public ProfileResponse verify(Long id, TransitionRequest request) {
        return transition(id, request, VerificationStatus.VERIFIED);
    }

    @Override
    @Transactional
    public ProfileResponse suspend(Long id, TransitionRequest request) {
        return transition(id, request, VerificationStatus.SUSPENDED);
    }

    private ProfileResponse transition(Long id, TransitionRequest request, VerificationStatus next) {
        User actor = account(Role.ADMIN);
        ExpertProfile profile = profile(id);
        if (request.version() == null || request.version() != profile.getVersion()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Expert profile changed; reload before retrying");
        }
        var previous = profile.getVerificationStatus();
        // Pending accounts may also be suspended during screening.
        if (previous == next || (next == VerificationStatus.SUSPENDED && previous != VerificationStatus.VERIFIED
                && previous != VerificationStatus.PENDING)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Unsupported expert status transition");
        }
        String reason = request.reason().strip();
        if (reason.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Reason is required");
        }
        profile.setVerificationStatus(next);
        if (next == VerificationStatus.VERIFIED) {
            profile.setVerifiedBy(actor);
            profile.setVerifiedAt(Instant.now());
            profile.setVerificationNote(reason);
        } else {
            profile.setSuspendedBy(actor);
            profile.setSuspendedAt(Instant.now());
            profile.setSuspensionReason(reason);
        }
        profiles.saveAndFlush(profile); // @Version conflict rolls back both status and audit.
        audits.save(new ExpertStatusAudit(actor.getId(), profile,
                next == VerificationStatus.SUSPENDED
                        ? "SUSPEND"
                        : previous == VerificationStatus.SUSPENDED ? "REINSTATE" : "VERIFY",
                previous, reason));
        return dto(profile);
    }

    private ProfileResponse dto(ExpertProfile p) {
        User u = p.getUser();
        return new ProfileResponse(p.getId(), u.getId(), u.getEmail(), u.isEnabled(), u.getRole().name(),
                p.getFullName(), p.getAffiliation(), p.getSpecialties(), p.getVerificationStatus(),
                p.getVerificationNote(), p.getVerifiedBy() == null ? null : p.getVerifiedBy().getId(),
                p.getVerifiedAt(), p.getSuspendedBy() == null ? null : p.getSuspendedBy().getId(), p.getSuspendedAt(),
                p.getSuspensionReason(), p.getCreatedAt(), p.getUpdatedAt(), p.getVersion());
    }
}
