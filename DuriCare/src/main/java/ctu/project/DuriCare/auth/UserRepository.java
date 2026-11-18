package ctu.project.DuriCare.auth;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = "farm")
    Optional<User> findByEmail(String email);

    // Scalar lookup avoids caching an unlocked User before the login/status serialization lock.
    @org.springframework.data.jpa.repository.Query("select u.id from User u where u.email = :email")
    Optional<Long> findIdByEmail(@org.springframework.data.repository.query.Param("email") String email);

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = "farm")
    Optional<User> findByIdAndRole(Long id, Role role);

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = "farm")
    @org.springframework.data.jpa.repository.Query("select u from User u where u.role = ctu.project.DuriCare.auth.Role.OWNER "
            + "and (:farmId is null or u.farm.id = :farmId) and (:enabled is null or u.enabled = :enabled)")
    org.springframework.data.domain.Page<User> findOwners(
            @org.springframework.data.repository.query.Param("farmId") Long farmId,
            @org.springframework.data.repository.query.Param("enabled") Boolean enabled,
            org.springframework.data.domain.Pageable page);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select u from User u where u.id = :id")
    Optional<User> findByIdForUpdate(@org.springframework.data.repository.query.Param("id") Long id);
}
