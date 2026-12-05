package ctu.project.duricare.knowledge.importing.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "knowledge.import")
public class ImportProperties {
    private boolean enabled = false;
    private String privateRoot;
    private Admission admission = new Admission();

    @Getter
    @Setter
    public static class Admission {
        private String connectionMode;
        private String jdbcUrl;
        private String username;
        private String password;
        private String topologyFile;
        private String topologySha256;
    }
}
