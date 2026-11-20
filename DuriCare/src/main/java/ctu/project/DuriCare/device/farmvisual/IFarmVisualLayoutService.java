package ctu.project.DuriCare.device.farmvisual;
import java.util.UUID;
public interface IFarmVisualLayoutService {
    void authorizeRead(long farmId);
    void authorizeWrite(long farmId);
    FarmVisualDtos.Layout read(long farmId);
    FarmVisualDtos.Receipt save(long farmId,FarmVisualLayoutRules.Save request);
    FarmVisualDtos.Receipt operation(long farmId,UUID operationId);
}
