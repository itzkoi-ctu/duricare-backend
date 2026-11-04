package ctu.project.DuriCare.device.source;

public interface ISourceRoutingService {
    SourceDtos.AssignmentResponse assign(Long streamId, SourceDtos.AssignmentRequest request);

    void disable(Long streamId, long expectedVersion);
}
