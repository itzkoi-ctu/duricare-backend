package ctu.project.DuriCare.knowledge.governance;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.UUID;

import static ctu.project.DuriCare.knowledge.governance.GovernanceDtos.*;

@RestController
@RequestMapping("/api/knowledge")
@PreAuthorize("hasAnyRole('ADMIN','EXPERT')")
@RequiredArgsConstructor
public class KnowledgeDraftController {
    private final IKnowledgeDraftService drafts;

    @PostMapping("/sources")
    public ResponseEntity<CreatedResponse> create(@RequestBody CreateRequest request) {
        var result = drafts.create(request);
        return ResponseEntity.created(URI.create("/api/knowledge/sources/" + result.source().id())).body(result);
    }

    @GetMapping("/sources")
    public PageResponse<SourceResponse> list(@RequestParam(defaultValue = "0") int page,
                                             @RequestParam(defaultValue = "20") int size,
                                             @RequestParam(required = false) RevisionStatus status) {
        return drafts.list(page, size, status);
    }

    @GetMapping("/sources/{id}")
    public SourceResponse source(@PathVariable UUID id) {
        return drafts.source(id);
    }

    @GetMapping("/revisions/{id}")
    public RevisionResponse revision(@PathVariable UUID id) {
        return drafts.revision(id);
    }

    @PutMapping("/revisions/{id}")
    public RevisionResponse save(@PathVariable UUID id, @RequestBody SaveRequest request) {
        return drafts.save(id, request);
    }

    @GetMapping("/sources/{id}/history")
    public PageResponse<AuditResponse> history(@PathVariable UUID id, @RequestParam(defaultValue = "0") int page,
                                               @RequestParam(defaultValue = "20") int size) {
        return drafts.history(id, page, size);
    }

    @PostMapping("/revisions/{id}/submit")
    public RevisionResponse submit(@PathVariable UUID id, @RequestBody SubmitRequest request) {
        return drafts.submit(id, request);
    }

    @PostMapping("/revisions/{id}/withdraw")
    public RevisionResponse withdraw(@PathVariable UUID id, @RequestBody WithdrawRequest request) {
        return drafts.withdraw(id, request);
    }

    @PostMapping("/sources/{id}/revisions")
    public ResponseEntity<RevisionResponse> next(@PathVariable UUID id, @RequestBody NewRevisionRequest request) {
        var result = drafts.nextRevision(id, request);
        return ResponseEntity.created(URI.create("/api/knowledge/revisions/" + result.id())).body(result);
    }

    @GetMapping("/sources/{id}/revisions")
    public PageResponse<RevisionSummary> revisions(@PathVariable UUID id, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return drafts.revisions(id, page, size);
    }

}
