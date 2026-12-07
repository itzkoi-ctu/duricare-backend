package ctu.project.duricare.care.planning.ai.controller;

import java.io.IOException;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import ctu.project.duricare.care.planning.ai.dto.CareAiView;
import ctu.project.duricare.care.planning.ai.service.CareAiFailure;
import ctu.project.duricare.care.planning.ai.service.CareAiProtocol;
import ctu.project.duricare.care.planning.ai.service.ICareAiService;
import ctu.project.duricare.care.planning.service.CareCommandCodec;
import ctu.project.duricare.care.planning.service.CareValue;

@RestController
@RequestMapping("/api/v2/care/ai-proposals")
@PreAuthorize("hasAnyRole('ADMIN','OWNER')")
public class CareAiController {
    private final ICareAiService service;

    public CareAiController(ICareAiService service) {
        this.service = service;
    }

    @ModelAttribute
    public void privateResponse(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
    }

    @PostMapping
    public ResponseEntity<CareAiView> create(HttpServletRequest request) {
        var admission = service.create(body(request, 262144));
        return ResponseEntity.status(admission.replay() ? 200 : 202).body(admission.proposal());
    }

    @GetMapping("/{proposalId}")
    public CareAiView read(@PathVariable String proposalId, @RequestParam String farmId, @RequestParam String zoneId) {
        return service.read(CareValue.decimal(farmId, "farmId", false), CareValue.decimal(zoneId, "zoneId", false),
                CareValue.uuid(proposalId));
    }

    private static byte[] body(HttpServletRequest request, int maximum) {
        try {
            byte[] bytes = request.getInputStream().readNBytes(maximum + 1);
            if (bytes.length == 0 || bytes.length > maximum) {
                throw new CareAiFailure(400, "CCPA_INVALID_REQUEST");
            }
            return bytes;
        } catch (IOException unavailable) {
            throw new CareAiFailure(400, "CCPA_INVALID_REQUEST");
        }
    }

    @PostMapping("/{proposalId}/cancel")
    public CareAiView cancel(@PathVariable String proposalId, HttpServletRequest request) {
        var input = CareAiProtocol.decode(body(request, 4096), 4096);
        CareCommandCodec.exact(input, Set.of("farmId", "zoneId", "expectedVersion"));
        return service.cancel(CareValue.version(input, "farmId", false), CareValue.version(input, "zoneId", false),
                CareValue.uuid(proposalId), CareValue.version(input, "expectedVersion", false));
    }
}
