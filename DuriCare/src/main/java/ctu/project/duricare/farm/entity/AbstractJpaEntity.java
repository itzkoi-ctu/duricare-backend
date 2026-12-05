package ctu.project.duricare.farm.entity;

import org.hibernate.proxy.HibernateProxy;

/**
 * Identity methods for the existing Long-ID Farm and Zone entities.
 *
 * <p>This Java superclass has no persistent fields or mapping annotations. Two
 * distinct transient instances are unequal; persisted identity is the concrete
 * entity type plus a non-null ID. Relations and mutable fields never participate.
 * The type-based hash stays stable when the database assigns an ID. It trades
 * hash distribution for stable membership in hashed collections.
 */
public abstract class AbstractJpaEntity {

    protected AbstractJpaEntity() {
    }

    public abstract Long getId();

    @Override
    public final boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof AbstractJpaEntity entity) || persistentType(this) != persistentType(entity)) {
            return false;
        }
        Object identifier = persistentIdentifier(this);
        return identifier != null && identifier.equals(persistentIdentifier(entity));
    }

    @Override
    public final int hashCode() {
        return persistentType(this).hashCode();
    }

    @Override
    public final String toString() {
        return persistentType(this).getSimpleName() + "[id=" + persistentIdentifier(this) + "]";
    }

    private static Class<?> persistentType(AbstractJpaEntity entity) {
        if (entity instanceof HibernateProxy proxy) {
            return proxy.getHibernateLazyInitializer().getPersistentClass();
        }
        return entity.getClass();
    }

    private static Object persistentIdentifier(AbstractJpaEntity entity) {
        if (entity instanceof HibernateProxy proxy) {
            // getIdentifier() may initialize a proxy under JPA proxy compliance.
            return proxy.getHibernateLazyInitializer().getInternalIdentifier();
        }
        return entity.getId();
    }
}
