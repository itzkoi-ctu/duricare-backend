package ctu.project.duricare.telemetry.source.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import ctu.project.duricare.telemetry.source.entity.SourceProvider;

public interface SourceProviderRepository extends JpaRepository<SourceProvider, Long> {
    Optional<SourceProvider> findByCode(String code);
}
