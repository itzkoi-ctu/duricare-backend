package ctu.project.duricare.identity.repository;

import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;

public interface UserRepository extends JpaRepository<User, Long> {
    @EntityGraph(attributePaths = "farm")
    Optional<User> findByEmail(String email);

    // Scalar lookup avoids caching an unlocked User before the login/status serialization lock.
    @Query("select u.id from User u where u.email = :email")
    Optional<Long> findIdByEmail(@Param("email") String email);

    @EntityGraph(attributePaths = "farm")
    Optional<User> findByIdAndRole(Long id, Role role);

    @EntityGraph(attributePaths = "farm")
    @Query("select u from User u where u.role = ctu.project.duricare.identity.entity.Role.OWNER "
            + "and (:farmId is null or u.farm.id = :farmId) and (:enabled is null or u.enabled = :enabled)")
    Page<User> findOwners(@Param("farmId") Long farmId, @Param("enabled") Boolean enabled, Pageable page);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> findByIdForUpdate(@Param("id") Long id);
}
