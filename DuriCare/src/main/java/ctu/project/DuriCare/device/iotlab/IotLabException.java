package ctu.project.DuriCare.device.iotlab;

/**
 * Fixed internal codes only: never include remote bodies, URLs, credentials or underlying causes.
 */
public class IotLabException extends RuntimeException {
    IotLabException(String code) {
        super(code);
    }
}
