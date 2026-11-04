package ctu.project.DuriCare.device.source;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import ctu.project.DuriCare.device.iotlab.IotLabSourceBindingService;

@RestController
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@RequestMapping("/api/v2/admin")
public class SourceAdminController {
    private final ISourceRegistryService registry;
    private final ISourceRoutingService routing;
    private final IotLabSourceBindingService binding;

    @PostMapping("/source-providers")
    @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public SourceDtos.ProviderResponse provider(@Valid @RequestBody SourceDtos.ProviderRequest r) {
        return registry.createProvider(r);
    }

    @PostMapping("/source-nodes")
    @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public SourceDtos.NodeResponse node(@Valid @RequestBody SourceDtos.NodeRequest r) {
        return registry.createNode(r);
    }

    @PostMapping("/source-streams")
    @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public SourceDtos.StreamResponse stream(@Valid @RequestBody SourceDtos.StreamRequest r) {
        return registry.createStream(r);
    }

    @PostMapping("/source-streams/{id}/assignments")
    public SourceDtos.AssignmentResponse assignment(@PathVariable @Positive Long id, @Valid @RequestBody SourceDtos.AssignmentRequest r) {
        return routing.assign(id, r);
    }

    @DeleteMapping("/source-streams/{id}/assignments/current")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void disable(@PathVariable @Positive Long id, @RequestParam @Positive long version) {
        routing.disable(id, version);
    }

    public record BindingRequest(@NotNull @Positive Long streamId,
                                 @NotNull @PositiveOrZero Long expectedMappingVersion) {
    }

    @PutMapping("/iotlab-mappings/{id}/source-binding")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void bind(@PathVariable @Positive Long id, @Valid @RequestBody BindingRequest r) {
        binding.bind(id, r.streamId(), r.expectedMappingVersion());
    }
}
