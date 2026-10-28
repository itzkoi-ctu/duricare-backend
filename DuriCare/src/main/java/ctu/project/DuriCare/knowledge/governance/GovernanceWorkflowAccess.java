package ctu.project.DuriCare.knowledge.governance;

import ctu.project.DuriCare.auth.*;
import ctu.project.DuriCare.expert.*;
import jakarta.persistence.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Account SHARE locks interoperate with the integrated profile->account SHARE guard.
 */
@Component
@RequiredArgsConstructor
class GovernanceWorkflowAccess {
    private final CurrentUserContext context;
    private final UserRepository users;
    private final GovernanceAccountRepository accounts;
    private final ExpertAuthorization experts;
    private final GovernanceSchemaCheck schema;
    private final EntityManager em;

    User actor(Role required, Long candidate) {
        var identity = context.getCurrentUser();
        if (identity.systemInvocation() || identity.role() != required) throw new ForbiddenException();
        var actor = users.findByEmail(identity.email()).orElseThrow(ForbiddenException::new);
        var ids = new TreeSet<Long>();
        ids.add(actor.getId());
        if (candidate != null && candidate > 0) ids.add(candidate);
        var locked = new ArrayList<User>();
        for (Long id : ids)
            users.findById(id).ifPresent(u -> {
                em.refresh(u, LockModeType.PESSIMISTIC_READ);
                locked.add(u);
            });
        // Never upgrade account SHARE to UPDATE; suspend already owns the profile row.
        locked.stream().filter(u -> u.getRole() == Role.EXPERT).map(u -> accounts.profile(u.getId())).flatMap(Optional::stream)
                .sorted(Comparator.comparing(ExpertProfile::getId)).forEach(p -> em.refresh(p, LockModeType.PESSIMISTIC_WRITE));
        if (!actor.isEnabled() || actor.getRole() != required || actor.getFarmId() != null)
            throw new ForbiddenException();
        if (required == Role.EXPERT) experts.requireVerifiedExpert();
        schema.requireReady();
        return actor;
    }

    void candidate(Long id, Long owner) {
        if (id == null || id <= 0 || id.equals(owner)) throw new GovernanceException(400, "invalid_reviewer");
        var user = users.findById(id).orElse(null);
        var p = accounts.profile(id).orElse(null);
        if (user == null || !user.isEnabled() || user.getRole() != Role.EXPERT || user.getFarmId() != null || p == null || p.getVerificationStatus() != VerificationStatus.VERIFIED)
            throw new GovernanceException(400, "invalid_reviewer");
    }
}
