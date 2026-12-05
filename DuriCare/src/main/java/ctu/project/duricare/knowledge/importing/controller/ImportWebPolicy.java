package ctu.project.duricare.knowledge.importing.controller;

import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

import jakarta.servlet.MultipartConfigElement;

import org.springframework.web.multipart.support.StandardServletMultipartResolver;

import ctu.project.duricare.knowledge.importing.exception.ImportFailure;
import ctu.project.duricare.knowledge.importing.service.ImportPolicy;

/** ON readiness requires the installed container policy, not property names alone. */
public final class ImportWebPolicy {
    private final AtomicBoolean connectorVerified = new AtomicBoolean();
    public void installed() {
        connectorVerified.set(true);
    }
    public void requireReady(Object resolver, MultipartConfigElement limits, String root) {
        if (!connectorVerified.get() || !(resolver instanceof LazyResolver)
                || limits.getMaxFileSize() != ImportPolicy.FILE_BYTES
                || limits.getMaxRequestSize() != ImportPolicy.REQUEST_BYTES || limits.getFileSizeThreshold() != 0
                || !Path.of(root).normalize().equals(Path.of(limits.getLocation()).normalize())) {
            throw new ImportFailure(503, "import_worker_unavailable");
        }
    }
    public static final class LazyResolver extends StandardServletMultipartResolver {
        public LazyResolver() {
            setResolveLazily(true);
            setStrictServletCompliance(true);
        }
        @Override
        public void setResolveLazily(boolean value) {
            if (!value) {
                throw new ImportFailure(503, "import_worker_unavailable");
            }
            super.setResolveLazily(true);
        }
        @Override
        public void setStrictServletCompliance(boolean value) {
            if (!value) {
                throw new ImportFailure(503, "import_worker_unavailable");
            }
            super.setStrictServletCompliance(true);
        }
    }
}
