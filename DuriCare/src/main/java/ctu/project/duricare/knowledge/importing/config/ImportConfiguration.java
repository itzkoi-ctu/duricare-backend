package ctu.project.duricare.knowledge.importing.config;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Clock;
import javax.sql.DataSource;

import jakarta.servlet.FilterChain;
import jakarta.servlet.MultipartConfigElement;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.coyote.http11.AbstractHttp11Protocol;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.multipart.MultipartResolver;

import ctu.project.duricare.knowledge.governance.service.IKnowledgeDraftService;
import ctu.project.duricare.knowledge.governance.service.ImportGovernanceAccess;
import ctu.project.duricare.knowledge.importing.controller.ImportHttp;
import ctu.project.duricare.knowledge.importing.controller.ImportWebPolicy;
import ctu.project.duricare.knowledge.importing.exception.ImportFailure;
import ctu.project.duricare.knowledge.importing.repository.ImportCatalog;
import ctu.project.duricare.knowledge.importing.repository.ImportProvenance;
import ctu.project.duricare.knowledge.importing.repository.ImportStore;
import ctu.project.duricare.knowledge.importing.service.ImportAdmission;
import ctu.project.duricare.knowledge.importing.service.ImportPolicy;
import ctu.project.duricare.knowledge.importing.service.ImportService;
import ctu.project.duricare.knowledge.importing.worker.ImportChildProcess;
import ctu.project.duricare.knowledge.importing.worker.ImportJanitor;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ImportProperties.class)
public class ImportConfiguration {
    @Bean
    FilterRegistrationBean<OncePerRequestFilter> importNoStore() {
        var filter = new OncePerRequestFilter() {
            protected void doFilterInternal(HttpServletRequest r, HttpServletResponse s, FilterChain c)
                    throws IOException, ServletException {
                if (ImportHttp.route(r)) {
                    s.setHeader("Cache-Control", "no-store");
                }
                c.doFilter(r, s);
            }
        };
        var registration = new FilterRegistrationBean<OncePerRequestFilter>(filter);
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 20);
        return registration;
    }
    @Bean
    FilterRegistrationBean<OncePerRequestFilter> importAuthorization(ImportProperties p, ImportGovernanceAccess access,
            ObjectProvider<ImportService> services, @Value("${spring.security.filter.order:-100}") int securityOrder) {
        var filter = new OncePerRequestFilter() {
            protected void doFilterInternal(HttpServletRequest r, HttpServletResponse s, FilterChain c)
                    throws IOException, ServletException {
                if (!ImportHttp.route(r)) {
                    c.doFilter(r, s);
                    return;
                }
                try {
                    String path = r.getRequestURI().substring(r.getContextPath().length());
                    boolean capabilities = path.equals("/api/knowledge/imports/capabilities")
                            && r.getMethod().equals("GET");
                    // AI routes perform actor-private ownership checks before their own feature/readiness gate.
                    if (path.matches("/api/knowledge/imports/[^/]+/ai-suggestions(?:/.*)?")) {
                        c.doFilter(r, s);
                        return;
                    }
                    boolean write = r.getMethod().equals("POST");
                    access.actor(write);
                    if (!capabilities && !p.isEnabled()) {
                        throw new ImportFailure(503, "import_disabled");
                    }
                    if (!capabilities) {
                        var service = services.getIfAvailable();
                        if (service == null) {
                            throw new ImportFailure(503, "import_worker_unavailable");
                        }
                        service.requireReady();
                    }
                    c.doFilter(r, s);
                } catch (RuntimeException e) {
                    if (s.isCommitted()) {
                        throw e;
                    }
                    ImportHttp.error(s, e);
                }
            }
        };
        var registration = new FilterRegistrationBean<OncePerRequestFilter>(filter);
        registration.setOrder(Math.addExact(securityOrder, 1));
        return registration;
    }
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(prefix = "knowledge.import", name = "enabled", havingValue = "true")
    static class Enabled {
        @Bean(destroyMethod = "close")
        ImportPrivateRoot importRoot(ImportProperties p) {
            if (p.getPrivateRoot() == null || p.getPrivateRoot().isBlank()) {
                throw new ImportFailure(503, "import_storage_not_ready");
            }
            return new ImportPrivateRoot(Path.of(p.getPrivateRoot()), Path.of(System.getProperty("user.dir")));
        }
        @Bean
        ImportTopology importTopology(ImportProperties p,
                @Value("${spring.jpa.properties.hibernate.default_schema:public}") String schema) {
            return ImportTopology.load(p.getAdmission(), schema);
        }
        @Bean(destroyMethod = "close")
        ImportAdmission importAdmission(ImportProperties p, ImportTopology topology) {
            return new ImportAdmission(() -> DriverManager.getConnection(p.getAdmission().getJdbcUrl(),
                    topology.driverProperties(p.getAdmission())), topology);
        }
        @Bean
        ImportChildProcess importChild() {
            return new ImportChildProcess();
        }
        @Bean
        ImportStore importStore(JdbcTemplate jdbc,
                @Value("${spring.jpa.properties.hibernate.default_schema:public}") String schema) {
            return new ImportStore(jdbc, schema);
        }
        @Bean
        ImportProvenance importProvenance(ImportStore store, ImportGovernanceAccess access) {
            return new ImportProvenance(store, access);
        }
        @Bean
        ImportService importService(ImportStore store, ImportProvenance provenance, ImportGovernanceAccess access,
                IKnowledgeDraftService drafts, @Qualifier("transactionManager") PlatformTransactionManager manager,
                ImportAdmission admission, ImportPrivateRoot root, ImportChildProcess child,
                @Qualifier("knowledgeGovernanceClock") Clock clock) {
            return new ImportService(store, provenance, access, drafts, new TransactionTemplate(manager), admission,
                    root, child, clock);
        }
        @Bean
        ImportWebPolicy importWebPolicy() {
            return new ImportWebPolicy();
        }
        @Bean
        SmartInitializingSingleton importReady(DataSource data, ImportStore store, ImportGovernanceAccess access,
                ImportAdmission admission, ImportPrivateRoot root, ImportChildProcess child, ImportJanitor janitor,
                ImportWebPolicy web, ImportProperties properties,
                @Qualifier("multipartResolver") MultipartResolver resolver, MultipartConfigElement limits,
                Environment environment) {
            return () -> {
                if (!"validate".equals(environment.getProperty("spring.jpa.hibernate.ddl-auto"))
                        || !"never".equals(environment.getProperty("spring.sql.init.mode"))) {
                    throw new ImportFailure(503, "import_schema_not_ready");
                }
                access.requireReady();
                ImportCatalog.requireReady(data, store.schema());
                web.requireReady(resolver, limits, properties.getPrivateRoot());
                try (var lease = admission.acquire(Long.MAX_VALUE)) {
                    lease.verifyNormalChannel(data);
                    var task = root.create();
                    lease.resourcesClean(false);
                    try {
                        child.probe(task, lease);
                    } finally {
                        task.close();
                        lease.resourcesClean(true);
                    }
                }
                janitor.start();
            };
        }
        @Bean(destroyMethod = "close")
        ImportJanitor importJanitor(ImportStore store, ImportPrivateRoot root, PlatformTransactionManager manager) {
            return new ImportJanitor(store, root, new TransactionTemplate(manager));
        }
        @Bean(name = "multipartResolver")
        ImportWebPolicy.LazyResolver importMultipartResolver() {
            return new ImportWebPolicy.LazyResolver();
        }
        @Bean
        MultipartConfigElement multipartConfigElement(ImportProperties p) {
            return new MultipartConfigElement(p.getPrivateRoot(), ImportPolicy.FILE_BYTES, ImportPolicy.REQUEST_BYTES,
                    0);
        }
        @Bean
        WebServerFactoryCustomizer<TomcatServletWebServerFactory> importTomcatPolicy(ImportWebPolicy policy) {
            return factory -> factory.addConnectorCustomizers(connector -> {
                connector.setMaxPartCount(1);
                connector.setMaxPartHeaderSize(8192);
                if (!(connector.getProtocolHandler() instanceof AbstractHttp11Protocol<?> protocol)) {
                    throw new ImportFailure(503, "import_worker_unavailable");
                }
                protocol.setDisableUploadTimeout(false);
                protocol.setConnectionUploadTimeout(30000);
                if (connector.getMaxPartCount() != 1 || connector.getMaxPartHeaderSize() != 8192
                        || protocol.getDisableUploadTimeout() || protocol.getConnectionUploadTimeout() != 30000) {
                    throw new ImportFailure(503, "import_worker_unavailable");
                }
                policy.installed();
            });
        }
    }
}
