package ctu.project.duricare.identity.owner.service;

import ctu.project.duricare.identity.owner.dto.OwnerDtos.CreateRequest;
import ctu.project.duricare.identity.owner.dto.OwnerDtos.EventPage;
import ctu.project.duricare.identity.owner.dto.OwnerDtos.OwnerPage;
import ctu.project.duricare.identity.owner.dto.OwnerDtos.OwnerResponse;
import ctu.project.duricare.identity.owner.dto.OwnerDtos.StatusRequest;

public interface IOwnerService {
    OwnerResponse create(CreateRequest request);
    /** Internal keyed bridge only; no controller accepts an encoded credential from a client. */
    OwnerResponse createPrepared(CreateRequest request, String encodedPassword);
    OwnerResponse get(Long id);
    OwnerPage list(int page, int size, Long farmId, Boolean enabled);
    OwnerResponse status(Long id, StatusRequest request);
    EventPage events(Long id, int page, int size);
}
