package ctu.project.duricare.telemetry.source.repository;

import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import ctu.project.duricare.telemetry.source.entity.SourceStream;

public interface SourceStreamRepository extends JpaRepository<SourceStream, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from SourceStream s where s.id=:id")
    Optional<SourceStream> lock(Long id);

    Optional<SourceStream> findByProviderIdAndExternalNamespaceAndExternalId(Long providerId, String externalNamespace,
            String externalId);

    boolean existsByProviderIdAndExternalId(Long providerId, String externalId);
}
