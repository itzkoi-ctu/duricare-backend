package ctu.project.duricare.knowledge.governance.controller;

import java.net.URI;
import java.util.UUID;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import ctu.project.duricare.knowledge.governance.entity.AssignmentStatus;
import ctu.project.duricare.knowledge.governance.entity.RevisionStatus;
import ctu.project.duricare.knowledge.governance.service.IKnowledgeReviewService;

import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.AssignRequest;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.AssignmentDetail;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.AssignmentSummary;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.DecisionRequest;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.DecisionResponse;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.PageResponse;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.ReassignRequest;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.ReviewerCandidate;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.RevisionSummary;

@RestController
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN','EXPERT')")
public class KnowledgeReviewController {
    private final IKnowledgeReviewService reviews;

    @GetMapping("/api/admin/knowledge/submissions")
    @PreAuthorize("hasRole('ADMIN')")
    public PageResponse<RevisionSummary> submissions(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size, @RequestParam(required = false) RevisionStatus status) {
        return reviews.submissions(page, size, status);
    }

    @GetMapping("/api/admin/knowledge/revisions/{id}/reviewer-candidates")
    @PreAuthorize("hasRole('ADMIN')")
    public PageResponse<ReviewerCandidate> candidates(@PathVariable UUID id, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return reviews.candidates(id, page, size);
    }

    @PostMapping("/api/admin/knowledge/revisions/{id}/assign")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<AssignmentDetail> assign(@PathVariable UUID id, @RequestBody AssignRequest request) {
        return created(reviews.assign(id, request));
    }

    @PostMapping("/api/admin/knowledge/revisions/{id}/reassign")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<AssignmentDetail> reassign(@PathVariable UUID id, @RequestBody ReassignRequest request) {
        return created(reviews.reassign(id, request));
    }

    private ResponseEntity<AssignmentDetail> created(AssignmentDetail a) {
        return ResponseEntity.created(URI.create("/api/knowledge/reviews/" + a.id())).body(a);
    }

    @GetMapping("/api/knowledge/reviews/assigned")
    @PreAuthorize("hasRole('EXPERT')")
    public PageResponse<AssignmentSummary> assigned(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size, @RequestParam(required = false) AssignmentStatus status) {
        return reviews.assigned(page, size, status);
    }

    @GetMapping("/api/knowledge/reviews/{id}")
    public AssignmentDetail review(@PathVariable UUID id) {
        return reviews.review(id);
    }

    @PostMapping("/api/knowledge/reviews/{id}/decision")
    @PreAuthorize("hasRole('EXPERT')")
    public DecisionResponse decide(@PathVariable UUID id, @RequestBody DecisionRequest request) {
        return reviews.decide(id, request);
    }
}
