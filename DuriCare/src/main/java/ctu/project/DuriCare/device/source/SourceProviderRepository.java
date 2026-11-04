package ctu.project.DuriCare.device.source;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface SourceProviderRepository extends JpaRepository<SourceProvider, Long> {
    Optional<SourceProvider> findByCode(String code);
}
