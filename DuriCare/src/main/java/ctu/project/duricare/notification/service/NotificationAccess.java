package ctu.project.duricare.notification.service;

import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.notification.dto.NotificationModels.Actor;
import ctu.project.duricare.notification.repository.NotificationRepository;

public final class NotificationAccess {
    private final CurrentUserContext context;
    private final NotificationRepository repository;

    public NotificationAccess(CurrentUserContext context, NotificationRepository repository) {
        this.context = context;
        this.repository = repository;
    }

    public Actor current(boolean lock) {
        var identity = context.requireOperationalUser();
        if (identity.systemInvocation()) {
            throw new ForbiddenException();
        }
        Actor actor = eligible(repository.actorByEmail(identity.email(), lock));
        if (!actor.role().equals(identity.role().name())
                || !java.util.Objects.equals(actor.farmId(), identity.farmId())) {
            throw new ForbiddenException();
        }
        return actor;
    }

    public Actor background(long id, boolean lock) {
        return eligible(repository.actor(id, lock));
    }

    public static Actor eligible(Actor actor) {
        if (!actor.enabled() || !(actor.role().equals("ADMIN") || actor.role().equals("OWNER"))
                || actor.role().equals("OWNER") && actor.farmId() == null) {
            throw new ForbiddenException();
        }
        return actor;
    }
}
