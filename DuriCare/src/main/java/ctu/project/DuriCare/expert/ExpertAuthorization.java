package ctu.project.DuriCare.expert;

import ctu.project.DuriCare.auth.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
        if (identity.systemInvocation() || identity.role() != Role.EXPERT) throw new ForbiddenException();
        var account = users.findByEmail(identity.email())
                .filter(u -> u.isEnabled() && u.getRole() == Role.EXPERT && u.getFarmId() == null)
                .orElseThrow(ForbiddenException::new);
        var profile = profiles.findByUser_Id(account.getId()).orElseThrow(ForbiddenException::new);
        if (!profile.getUser().getId().equals(account.getId())
                || profile.getVerificationStatus() != VerificationStatus.VERIFIED) throw new ForbiddenException();
    }
}
