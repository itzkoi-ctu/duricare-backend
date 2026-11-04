package ctu.project.DuriCare.device.source;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;

import java.util.Optional;

public interface SourceStreamRepository extends JpaRepository<SourceStream, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from SourceStream s where s.id=:id")
    Optional<SourceStream> lock(Long id);

    Optional<SourceStream> findByProviderIdAndExternalNamespaceAndExternalId(Long providerId, String externalNamespace, String externalId);

    boolean existsByProviderIdAndExternalId(Long providerId, String externalId);
}
