package ctu.project.DuriCare.device.farmvisual;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.io.IOException;
import java.util.Set;

@RestController
@RequestMapping("/api/v2/farms/{farmId}/layout")
@PreAuthorize("hasAnyRole('ADMIN','OWNER')")
public class FarmVisualController {
    private final IFarmVisualLayoutService service;
    private final FarmVisualRequestCodec codec=new FarmVisualRequestCodec();
    public FarmVisualController(IFarmVisualLayoutService service){this.service=service;}
    @GetMapping public ResponseEntity<FarmVisualDtos.Layout> read(@PathVariable long farmId,HttpServletRequest request){
        service.authorizeRead(farmId);query(request);return result(service.read(farmId));
    }
    @PutMapping @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<FarmVisualDtos.Receipt> save(@PathVariable long farmId,HttpServletRequest request) throws IOException {
        service.authorizeWrite(farmId);query(request);
        if(request.getContentType()==null||!request.getContentType().matches("(?i)application/json(?:\\s*;\\s*charset=utf-8)?"))throw FarmVisualFailure.invalid("FV_REQUEST_INVALID");
        var body=codec.read(request.getInputStream(),request.getHeader("Content-Encoding"));
        return result(service.save(farmId,body));
    }
    @GetMapping("/operations/{operationId}") @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<FarmVisualDtos.Receipt> operation(@PathVariable long farmId,@PathVariable String operationId,HttpServletRequest request){
        service.authorizeWrite(farmId);query(request);return result(service.operation(farmId,FarmVisualLayoutRules.operationId(operationId)));
    }
    private static void query(HttpServletRequest request){if(!request.getParameterMap().isEmpty())throw FarmVisualFailure.invalid("FV_REQUEST_INVALID");}
    private static <T>ResponseEntity<T> result(T value){return ResponseEntity.ok().header("Cache-Control","no-store").body(value);}
}
