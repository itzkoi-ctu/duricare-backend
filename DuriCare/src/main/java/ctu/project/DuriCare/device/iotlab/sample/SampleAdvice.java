package ctu.project.DuriCare.device.iotlab.sample;

import java.util.Map;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestControllerAdvice(assignableTypes=SampleController.class)
public class SampleAdvice {
    @ExceptionHandler(SampleFailure.class) public ResponseEntity<Map<String,Object>> failure(SampleFailure e){
        var body=new java.util.LinkedHashMap<String,Object>();body.put("code",e.code);if(e.operationId!=null)body.put("operationId",e.operationId.toString());
        return ResponseEntity.status(e.status).cacheControl(CacheControl.noStore()).body(body);
    }
}
