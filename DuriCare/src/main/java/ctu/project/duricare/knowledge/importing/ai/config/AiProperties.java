package ctu.project.duricare.knowledge.importing.ai.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("knowledge.import.ai")
public class AiProperties {
    private boolean enabled;
    private String databaseRoleProfile = "UNVERIFIED", databaseRoleEvidenceFile = "", databaseRoleEvidenceSha256 = "";
    public boolean isEnabled() {
        return enabled;
    }
    public void setEnabled(boolean v) {
        enabled = v;
    }
    public String getDatabaseRoleProfile() {
        return databaseRoleProfile;
    }
    public void setDatabaseRoleProfile(String v) {
        databaseRoleProfile = v;
    }
    public String getDatabaseRoleEvidenceFile() {
        return databaseRoleEvidenceFile;
    }
    public void setDatabaseRoleEvidenceFile(String v) {
        databaseRoleEvidenceFile = v;
    }
    public String getDatabaseRoleEvidenceSha256() {
        return databaseRoleEvidenceSha256;
    }
    public void setDatabaseRoleEvidenceSha256(String v) {
        databaseRoleEvidenceSha256 = v;
    }
}
