package ctu.project.DuriCare.knowledge.importing;

import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import org.springframework.beans.factory.ObjectProvider;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.*;
import static ctu.project.DuriCare.knowledge.importing.ImportDtos.*;

@RestController
@RequestMapping("/api/knowledge")
@org.springframework.security.access.prepost.PreAuthorize("hasAnyRole('ADMIN','EXPERT')")
public class ImportController {
    private final ObjectProvider<ImportService> services;private final ImportProperties properties;
    public ImportController(ObjectProvider<ImportService> services,ImportProperties properties){this.services=services;this.properties=properties;}
    private ImportService service(){if(!properties.isEnabled())throw new ImportFailure(503,"import_disabled");var s=services.getIfAvailable();if(s==null)throw new ImportFailure(503,"import_worker_unavailable");return s;}
    @GetMapping("/imports/capabilities") public Capabilities capabilities(){return new Capabilities(properties.isEnabled(),List.of("text/plain","text/markdown","application/pdf","application/vnd.openxmlformats-officedocument.wordprocessingml.document"),false,1L,new Limits(5242880L,6291456L,2097152L,120000L,100L,20L,8000L,1800L));}
    @PostMapping("/imports") public ResponseEntity<PreviewSession> upload(HttpServletRequest request){var p=service().upload(request);return ResponseEntity.created(URI.create("/api/knowledge/imports/"+p.id())).body(p);}
    @GetMapping("/imports") public SessionPage list(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){return service().list(page,size);}
    @GetMapping("/imports/{id}") public PreviewSession get(@PathVariable String id){return service().get(ImportHttp.uuid(id));}
    @DeleteMapping("/imports/{id}") public ResponseEntity<Void> cancel(@PathVariable String id,@RequestParam long version){service().cancel(ImportHttp.uuid(id),version);return ResponseEntity.noContent().build();}
    @PostMapping("/imports/{id}/confirm") public ResponseEntity<ConfirmReceipt> confirm(@PathVariable String id,HttpServletRequest request){
        String type=request.getContentType();if(type==null||!type.split(";",2)[0].strip().equalsIgnoreCase("application/json"))throw new ImportFailure(415,"unsupported_format");
        var r=service().confirm(ImportHttp.uuid(id),request);return ResponseEntity.status(r.replayed()?200:201).location(URI.create("/api/knowledge/sources/"+r.created().source().id())).body(r);}
    @GetMapping("/revisions/{id}/import-provenance") public ProvenanceView provenance(@PathVariable String id){return service().provenance(ImportHttp.uuid(id));}
}
