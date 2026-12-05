package ctu.project.duricare.identity.expert.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.expert.entity.VerificationStatus;
import ctu.project.duricare.identity.expert.repository.ExpertProfileRepository;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.CurrentUserContext;

@Service
@RequiredArgsConstructor
public class ExpertAuthorization {
    private final CurrentUserContext context;
    private final UserRepository users;
    private final ExpertProfileRepository profiles;

    /**
     * Fresh read on every call; status is never a JWT claim or cached review capability.
     */
    @Transactional(readOnly = true)
    public void requireVerifiedExpert() {
        var identity = context.getCurrentUser();
        if (identity.systemInvocation() || identity.role() != Role.EXPERT) {
            throw new ForbiddenException();
        }
        var account = users.findByEmail(identity.email())
                .filter(u -> u.isEnabled() && u.getRole() == Role.EXPERT && u.getFarmId() == null)
                .orElseThrow(ForbiddenException::new);
        var profile = profiles.findByUser_Id(account.getId()).orElseThrow(ForbiddenException::new);
        if (!profile.getUser().getId().equals(account.getId())
                || profile.getVerificationStatus() != VerificationStatus.VERIFIED) {
            throw new ForbiddenException();
        }
    }
}
