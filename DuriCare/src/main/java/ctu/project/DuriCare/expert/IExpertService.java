package ctu.project.DuriCare.expert;

import ctu.project.DuriCare.expert.ExpertDtos.*;

public interface IExpertService {
    ProfileResponse create(CreateRequest request);

    ProfilePage list(int page, int size);

    ProfileResponse get(Long id);

    ProfileResponse ownProfile();

    ProfileResponse verify(Long id, TransitionRequest request);

    ProfileResponse suspend(Long id, TransitionRequest request);
}
