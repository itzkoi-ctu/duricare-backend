package ctu.project.duricare.knowledge.publication.controller;

import java.net.URI;
import java.util.Set;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import ctu.project.duricare.knowledge.publication.exception.PublicationException;
import ctu.project.duricare.knowledge.publication.service.IPublicationService;

import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.Detail;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.Event;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.Head;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.Job;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.JobDetail;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.OperationReceipt;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.Page;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.PublishRequest;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.Receipt;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.RetryRequest;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.Summary;

@RestController
@RequestMapping("/api/admin/knowledge")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class PublicationController {
    private final IPublicationService service;
    private static final String PUBLICATION = "/api/admin/knowledge/publications/";
    private static final String JOB = "/api/admin/knowledge/publication-jobs/";
    private static final Set<String> PUBLICATION_STATES = Set.of("PENDING", "ACTIVE", "SUPERSEDED", "REVOKED");
    private static final Set<String> JOB_STATES = Set.of("QUEUED", "RUNNING", "RETRY_WAIT", "WAITING_GATE", "SUCCEEDED",
            "FAILED", "CANCELLED");

    private static void query(HttpServletRequest request, String... allowed) {
        var keys = Set.of(allowed);
        request.getParameterMap().forEach((k, v) -> {
            if (!keys.contains(k) || v.length != 1 || v[0].isBlank()) {
                throw PublicationException.invalid();
            }
        });
    }

    private static int number(HttpServletRequest r, String key, int fallback) {
        String raw = r.getParameter(key);
        if (raw == null) {
            return fallback;
        }
        try {
            if (!raw.matches("[0-9]+")) {
                throw new NumberFormatException();
            }
            return Integer.parseInt(raw);
        } catch (NumberFormatException failure) {
            throw new PublicationException(400, "invalid_page");
        }
    }

    private static String state(HttpServletRequest r, String key, Set<String> values) {
        String value = r.getParameter(key);
        if (value != null && !values.contains(value)) {
            throw PublicationException.invalid();
        }
        return value;
    }

    private static UUID optionalUuid(String value) {
        if (value == null) {
            return null;
        }
        try {
            UUID id = UUID.fromString(value);
            if (!id.toString().equals(value)) {
                throw new IllegalArgumentException();
            }
            return id;
        } catch (IllegalArgumentException failure) {
            throw PublicationException.invalid();
        }
    }

    @GetMapping("/sources/{id}/publication-head")
    public Head head(@PathVariable UUID id, HttpServletRequest r) {
        query(r);
        return service.head(id);
    }

    @PostMapping("/sources/{id}/publications")
    public ResponseEntity<Receipt> publish(@PathVariable UUID id, @RequestBody PublishRequest body,
            HttpServletRequest r) {
        query(r);
        var result = service.publish(id, body);
        return ResponseEntity.accepted().location(URI.create(PUBLICATION + result.publication().id())).body(result);
    }

    @GetMapping("/publications")
    public Page<Summary> publications(HttpServletRequest r) {
        query(r, "page", "size", "sourceId", "status");
        return service.publications(number(r, "page", 0), number(r, "size", 20),
                optionalUuid(r.getParameter("sourceId")), state(r, "status", PUBLICATION_STATES));
    }

    @GetMapping("/publications/{id}")
    public Detail detail(@PathVariable UUID id, HttpServletRequest r) {
        query(r);
        return service.detail(id);
    }

    @PostMapping("/publications/{id}/retry")
    public ResponseEntity<Receipt> retry(@PathVariable UUID id, @RequestBody RetryRequest body, HttpServletRequest r) {
        query(r);
        var result = service.retry(id, body);
        return ResponseEntity.accepted().location(URI.create(JOB + result.job().id())).body(result);
    }

    @PostMapping("/publications/{id}/revoke")
    public Receipt revoke(@PathVariable UUID id, @RequestBody RetryRequest body, HttpServletRequest r) {
        query(r);
        return service.revoke(id, body);
    }

    @GetMapping("/publications/{id}/jobs")
    public Page<Job> jobs(@PathVariable UUID id, HttpServletRequest r) {
        query(r, "page", "size", "kind", "status");
        return service.jobs(id, number(r, "page", 0), number(r, "size", 20),
                state(r, "kind", Set.of("INDEX", "CLEANUP")), state(r, "status", JOB_STATES));
    }

    @GetMapping("/publication-jobs/{id}")
    public JobDetail job(@PathVariable UUID id, HttpServletRequest r) {
        query(r, "runPage", "runSize");
        return service.job(id, number(r, "runPage", 0), number(r, "runSize", 20));
    }

    @PostMapping("/publication-jobs/{id}/retry-cleanup")
    public ResponseEntity<Receipt> retryCleanup(@PathVariable UUID id, @RequestBody RetryRequest body,
            HttpServletRequest r) {
        query(r);
        var result = service.retryCleanup(id, body);
        return ResponseEntity.accepted().location(URI.create(JOB + result.job().id())).body(result);
    }

    @GetMapping("/publications/{id}/events")
    public Page<Event> events(@PathVariable UUID id, HttpServletRequest r) {
        query(r, "page", "size");
        return service.events(id, number(r, "page", 0), number(r, "size", 20));
    }

    @GetMapping("/publication-operations/{id}")
    public OperationReceipt operation(@PathVariable UUID id, HttpServletRequest r) {
        query(r);
        return service.operation(id);
    }
}
