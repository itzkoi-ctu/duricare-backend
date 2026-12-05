package ctu.project.duricare.knowledge.governance.controller;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import ctu.project.duricare.knowledge.governance.service.KnowledgeCitationReader;

@RestControllerAdvice
public class KnowledgeCitationAdvice {
    @ExceptionHandler(KnowledgeCitationReader.CitationUnavailable.class)
    public ResponseEntity<Map<String, String>> unavailable(KnowledgeCitationReader.CitationUnavailable failure) {
        return ResponseEntity.status(failure.status()).header("Cache-Control", "no-store")
                .body(Map.of("error", "citation_unavailable", "code", failure.code()));
    }
}
