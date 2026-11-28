package ctu.project.DuriCare.device.iotlab.sample;

import java.util.*;
public interface ISampleService {
    record Response(int status,Map<String,Object> body){}
    void authorize();
    Response execute(SampleCodec.Command command);
    Map<String,Object> read(UUID operationId);
}
