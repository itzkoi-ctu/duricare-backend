package ctu.project.duricare.telemetry.source.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import ctu.project.duricare.telemetry.iotlab.service.IotLabSourceBindingService;
import ctu.project.duricare.telemetry.source.dto.SourceDtos;
import ctu.project.duricare.telemetry.source.service.ISourceRegistryService;
import ctu.project.duricare.telemetry.source.service.ISourceRoutingService;

@RestController
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@RequestMapping("/api/v2/admin")
public class SourceAdminController {
    private final ISourceRegistryService registry;
    private final ISourceRoutingService routing;
    private final IotLabSourceBindingService binding;

    @PostMapping("/source-providers")
    @ResponseStatus(HttpStatus.CREATED)
    public SourceDtos.ProviderResponse provider(@Valid @RequestBody SourceDtos.ProviderRequest r) {
        return registry.createProvider(r);
    }

    @PostMapping("/source-nodes")
    @ResponseStatus(HttpStatus.CREATED)
    public SourceDtos.NodeResponse node(@Valid @RequestBody SourceDtos.NodeRequest r) {
        return registry.createNode(r);
    }

    @PostMapping("/source-streams")
    @ResponseStatus(HttpStatus.CREATED)
    public SourceDtos.StreamResponse stream(@Valid @RequestBody SourceDtos.StreamRequest r) {
        return registry.createStream(r);
    }

    @PostMapping("/source-streams/{id}/assignments")
    public SourceDtos.AssignmentResponse assignment(@PathVariable @Positive Long id,
            @Valid @RequestBody SourceDtos.AssignmentRequest r) {
        return routing.assign(id, r);
    }

    @DeleteMapping("/source-streams/{id}/assignments/current")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void disable(@PathVariable @Positive Long id, @RequestParam @Positive long version) {
        routing.disable(id, version);
    }

    public record BindingRequest(@NotNull @Positive Long streamId,
            @NotNull @PositiveOrZero Long expectedMappingVersion) {
    }

    @PutMapping("/iotlab-mappings/{id}/source-binding")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void bind(@PathVariable @Positive Long id, @Valid @RequestBody BindingRequest r) {
        binding.bind(id, r.streamId(), r.expectedMappingVersion());
    }
}
