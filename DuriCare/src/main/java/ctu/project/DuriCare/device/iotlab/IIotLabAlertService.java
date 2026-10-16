package ctu.project.DuriCare.device.iotlab;

public interface IIotLabAlertService {
    void evaluate(IotLabStreamMapping mapping, String newestSavedExternalId);
}
