package ctu.project.DuriCare.device.farmvisual;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import java.util.List;
import java.util.Map;

@RestControllerAdvice(assignableTypes={FarmVisualController.class,ctu.project.DuriCare.device.controller.ZoneController.class})
@org.springframework.core.annotation.Order(org.springframework.core.Ordered.HIGHEST_PRECEDENCE)
public final class FarmVisualHttpAdvice {
    @ExceptionHandler(FarmVisualFailure.class)
    public ResponseEntity<Map<String,Object>> failure(FarmVisualFailure error){return ResponseEntity.status(error.status()).header("Cache-Control","no-store").body(Map.of("error","farm_visual_error","code",error.code(),"fieldErrors",List.of()));}
}
