package ctu.project.DuriCare.device.source;

public interface ISourceRegistryService {
    SourceDtos.ProviderResponse createProvider(SourceDtos.ProviderRequest request);

    SourceDtos.NodeResponse createNode(SourceDtos.NodeRequest request);

    SourceDtos.StreamResponse createStream(SourceDtos.StreamRequest request);
}
