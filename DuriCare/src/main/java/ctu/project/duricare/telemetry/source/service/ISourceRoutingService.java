package ctu.project.duricare.telemetry.source.service;

import ctu.project.duricare.telemetry.source.dto.SourceDtos;

public interface ISourceRoutingService {
    SourceDtos.AssignmentResponse assign(Long streamId, SourceDtos.AssignmentRequest request);

    void disable(Long streamId, long expectedVersion);
}
