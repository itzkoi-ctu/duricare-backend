package ctu.project.duricare.knowledge.importing.ai.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

import ctu.project.duricare.knowledge.importing.ai.config.AiProperties;
import ctu.project.duricare.knowledge.importing.ai.dto.AiProtocol;
import ctu.project.duricare.knowledge.importing.ai.exception.AiFailure;
import ctu.project.duricare.knowledge.importing.ai.repository.AiCatalog;

/** KIA-ROLE-1 accepts only the reviewed existing privileged primary connection. */
public final class AiRoleProfile {
    private final JsonNode evidence;
    public AiRoleProfile(AiProperties p) {
        try {
            if (!"PRIVILEGED_COMPAT_V1".equals(p.getDatabaseRoleProfile())
                    || !p.getDatabaseRoleEvidenceSha256().matches("[0-9a-f]{64}")) {
                throw new IOException();
            }
            String value = p.getDatabaseRoleEvidenceFile();
            if (value.startsWith("\\\\") || value.startsWith("//")) {
                throw new IOException();
            }
            Path file = Path.of(value);
            if (!file.isAbsolute() || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)
                    || Files.size(file) > 65536) {
                throw new IOException();
            }
            for (Path at = file; at != null; at = at.getParent()) {
                if (Files.isSymbolicLink(at)) {
                    throw new IOException();
                }
            }
            byte[] bytes;
            try (var in = Files.newInputStream(file)) {
                bytes = in.readNBytes(65537);
            }
            if (bytes.length > 65536 || !AiCanonical.sha(bytes).equals(p.getDatabaseRoleEvidenceSha256())) {
                throw new IOException();
            }
            evidence = AiCanonical.parse(bytes, 65536);
            AiCanonical.fields(evidence, "schemaVersion", "profile", "approvalReference", "database", "schema",
                    "sessionUser", "currentUser", "roleAttributes", "memberships", "objectOwners", "dataApiExcluded");
            AiProtocol.fixed(evidence, "schemaVersion", "KIA-ROLE-EVIDENCE-1");
            AiProtocol.fixed(evidence, "profile", "PRIVILEGED_COMPAT_V1");
            String approval = AiProtocol.text(evidence, "approvalReference");
            if (approval.isBlank() || approval.length() > 200 || !evidence.get("dataApiExcluded").isBoolean()
                    || !evidence.get("dataApiExcluded").asBoolean()) {
                throw new IOException();
            }
            var role = evidence.get("roleAttributes");
            AiCanonical.fields(role, "login", "superuser", "bypassRls", "createDb", "createRole");
            for (var field : role.properties()) {
                if (!field.getValue().isBoolean()) {
                    throw new IOException();
                }
            }
            if (!role.get("login").asBoolean() || role.get("superuser").asBoolean()
                    || !role.get("bypassRls").asBoolean()) {
                throw new IOException();
            }
            if (!AiProtocol.text(evidence, "sessionUser").equals(AiProtocol.text(evidence, "currentUser"))) {
                throw new IOException();
            }
        } catch (RuntimeException | IOException invalid) {
            throw new AiFailure(503, "ai_schema_not_ready");
        }
    }
    public static String roleSql() {
        return "SELECT jsonb_build_object('login',rolcanlogin,'superuser',rolsuper,'bypassRls',rolbypassrls,'createDb',rolcreatedb,'createRole',rolcreaterole)::text FROM pg_roles WHERE rolname=current_user";
    }
    public void transaction(JdbcTemplate jdbc) {
        try {
            var actual = AiCanonical
                    .parse(jdbc.queryForObject(roleSql(), String.class).getBytes(StandardCharsets.UTF_8), 4096);
            var who = jdbc
                    .queryForMap("SELECT current_database() AS db,session_user AS session,current_user AS current");
            if (!actual.equals(evidence.get("roleAttributes"))
                    || !Objects.equals(who.get("db"), evidence.get("database").asString())
                    || !Objects.equals(who.get("session"), evidence.get("sessionUser").asString())
                    || !Objects.equals(who.get("current"), evidence.get("currentUser").asString())) {
                throw new AiFailure(503, "ai_schema_not_ready");
            }
        } catch (RuntimeException e) {
            throw new AiFailure(503, "ai_schema_not_ready");
        }
    }
    public static String membershipsSql() {
        return "SELECT coalesce(jsonb_agg(jsonb_build_object('member',m.rolname,'role',r.rolname,'inherit',a.inherit_option,'set',a.set_option,'admin',a.admin_option) ORDER BY m.rolname,r.rolname),'[]')::text FROM pg_auth_members a JOIN pg_roles m ON m.oid=a.member JOIN pg_roles r ON r.oid=a.roleid WHERE pg_has_role(current_user,m.oid,'MEMBER')";
    }
    public static String ownersSql(String schema) {
        AiCatalog.identifier(schema);
        return "SELECT jsonb_build_object('schema',(SELECT pg_get_userbyid(nspowner) FROM pg_namespace WHERE nspname='"
                + schema
                + "'),'tables',(SELECT jsonb_object_agg(relname,pg_get_userbyid(relowner) ORDER BY relname) FROM pg_class WHERE relnamespace=to_regnamespace('"
                + schema
                + "') AND relkind='r'),'functions',(SELECT jsonb_object_agg(proname,pg_get_userbyid(proowner) ORDER BY proname) FROM pg_proc WHERE pronamespace=to_regnamespace('"
                + schema + "')))::text";
    }
    public void startup(JdbcTemplate jdbc, String schema) {
        transaction(jdbc);
        if (!schema.equals(evidence.get("schema").asString())) {
            throw new AiFailure(503, "ai_schema_not_ready");
        }
        for (var pair : List.of(Map.entry("memberships", membershipsSql()),
                Map.entry("objectOwners", ownersSql(schema)))) {
            String value = jdbc.queryForObject(pair.getValue(), String.class);
            if (!AiCanonical.parse(value.getBytes(StandardCharsets.UTF_8), 65536).equals(evidence.get(pair.getKey()))) {
                throw new AiFailure(503, "ai_schema_not_ready");
            }
        }
        Long inheritedBrowser = jdbc.queryForObject(
                "SELECT count(*) FROM pg_roles WHERE rolname IN('anon','authenticated') AND (rolsuper OR rolbypassrls OR pg_has_role(oid,current_user,'MEMBER'))",
                Long.class);
        Long unsafeDefaults = jdbc.queryForObject(
                "SELECT count(*) FROM pg_default_acl d,LATERAL aclexplode(d.defaclacl) a WHERE d.defaclrole=(SELECT oid FROM pg_roles WHERE rolname=current_user) AND (d.defaclnamespace=0 OR d.defaclnamespace=to_regnamespace(?)) AND a.grantee<>d.defaclrole",
                Long.class, schema);
        String exposed = jdbc.queryForObject("SELECT current_setting('pgrst.db_schemas',true)", String.class);
        if (inheritedBrowser != 0 || unsafeDefaults != 0
                || (exposed != null && Arrays.stream(exposed.split(",")).map(String::strip).anyMatch(schema::equals))) {
            throw new AiFailure(503, "ai_schema_not_ready");
        }
        // Data API exclusion is an explicit operator-attested release fact, not inferred from RLS.
        AiCatalog.require(jdbc, schema);
    }
}
