package ctu.project.DuriCare.device.source;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import java.util.Map;
import static ctu.project.DuriCare.device.source.SourceDiscoveryDtos.*;
@RestController @RequestMapping("/api/v2/admin") @PreAuthorize("hasRole('ADMIN')")
public class SourceDiscoveryController {
 private final ISourceDiscoveryService service;
 public SourceDiscoveryController(ISourceDiscoveryService service){this.service=service;}
 @GetMapping("/source-providers") public ResponseEntity<Inventory<Provider>> providers(HttpServletRequest r){return result(service.providers(r.getParameterMap()));}
 @GetMapping("/source-streams") public ResponseEntity<Inventory<Stream>> streams(HttpServletRequest r){return result(service.streams(r.getParameterMap()));}
 @GetMapping("/source-streams/{id}") public ResponseEntity<Stream> detail(@PathVariable String id,HttpServletRequest r){return result(service.detail(id,r.getParameterMap()));}
 @GetMapping("/source-routing-contract") public ResponseEntity<Map<String,Object>> contract(HttpServletRequest r){return result(service.contract(r.getParameterMap()));}
 private static <T>ResponseEntity<T> result(T value){return ResponseEntity.ok().header("Cache-Control","no-store").body(value);}
}
