package ctu.project.duricare.identity.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import ctu.project.duricare.identity.entity.RefreshToken;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {
    Optional<RefreshToken> findByTokenHash(String tokenHash);

    Optional<RefreshToken> findByTokenHashAndUser_Id(String tokenHash, Long userId);

    List<RefreshToken> findByUser_IdAndRevokedFalse(Long userId);

    // Scalar lookup before acquiring the user lock avoids caching stale token state while waiting.
    @Query("select t.user.id from RefreshToken t where t.tokenHash = :hash")
    Optional<Long> findUserIdByTokenHash(@Param("hash") String hash);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update RefreshToken t set t.revoked = true where t.familyId = :familyId")
    int revokeFamily(@Param("familyId") UUID familyId);

    @Modifying(flushAutomatically = true)
    @Query("update RefreshToken t set t.revoked = true where t.user.id = :userId and t.revoked = false")
    int revokeUser(@Param("userId") Long userId);

    @Modifying
    @Query("delete from RefreshToken t where t.revoked = true and t.expiresAt < :cutoff")
    int deleteRetainedRevokedTokens(@Param("cutoff") Instant cutoff);
}
