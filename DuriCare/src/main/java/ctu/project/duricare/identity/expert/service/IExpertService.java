package ctu.project.duricare.identity.expert.service;

import ctu.project.duricare.identity.expert.dto.ExpertDtos.CreateRequest;
import ctu.project.duricare.identity.expert.dto.ExpertDtos.ProfilePage;
import ctu.project.duricare.identity.expert.dto.ExpertDtos.ProfileResponse;
import ctu.project.duricare.identity.expert.dto.ExpertDtos.TransitionRequest;

public interface IExpertService {
    ProfileResponse create(CreateRequest request);

    ProfilePage list(int page, int size);

    ProfileResponse get(Long id);

    ProfileResponse ownProfile();

    ProfileResponse verify(Long id, TransitionRequest request);

    ProfileResponse suspend(Long id, TransitionRequest request);
}
