package ctu.project.DuriCare.owner;
import ctu.project.DuriCare.owner.OwnerDtos.*;
public interface IOwnerService {
    OwnerResponse create(CreateRequest request);
    OwnerResponse get(Long id);
    OwnerPage list(int page, int size, Long farmId, Boolean enabled);
    OwnerResponse status(Long id, StatusRequest request);
    EventPage events(Long id, int page, int size);
}
