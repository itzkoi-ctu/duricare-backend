package ctu.project.duricare.telemetry.source.service;

import ctu.project.duricare.telemetry.source.dto.SourceDtos;

public interface ISourceRegistryService {
    SourceDtos.ProviderResponse createProvider(SourceDtos.ProviderRequest request);

    SourceDtos.NodeResponse createNode(SourceDtos.NodeRequest request);

    SourceDtos.StreamResponse createStream(SourceDtos.StreamRequest request);
}
