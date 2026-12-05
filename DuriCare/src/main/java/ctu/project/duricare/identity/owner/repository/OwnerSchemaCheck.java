package ctu.project.duricare.identity.owner.repository;

import java.util.HashMap;
import java.util.Map;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.DependsOn;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Read-only readiness even when ddl-auto=none. Global schema-generation safety blocks automatic DDL. */
@Component
@DependsOn("entityManagerFactory")
public class OwnerSchemaCheck implements InitializingBean {
    private static final String AUDIT_CHECK = "CHECK ((((length(btrim((reason)::text)) >= 1) AND (length(btrim((reason)::text)) <= 4000)) AND (version >= 0) AND ((((action)::text = 'CREATE'::text) AND (from_enabled IS NULL) AND (from_version IS NULL) AND to_enabled AND (version = 0)) OR (((action)::text = 'ENABLE'::text) AND (from_enabled IS NOT NULL) AND (from_enabled = false) AND (to_enabled = true) AND (from_version IS NOT NULL) AND (from_version >= 0) AND (version = (from_version + 1))) OR (((action)::text = 'DISABLE'::text) AND (from_enabled IS NOT NULL) AND (from_enabled = true) AND (to_enabled = false) AND (from_version IS NOT NULL) AND (from_version >= 0) AND (version = (from_version + 1))))))";
    // Exact dump/restore form: PostgreSQL flattens this AND group; all transition predicates remain.
    private static final String RESTORED_AUDIT_CHECK = "CHECK (((length(btrim((reason)::text)) >= 1) AND (length(btrim((reason)::text)) <= 4000) AND (version >= 0) AND ((((action)::text = 'CREATE'::text) AND (from_enabled IS NULL) AND (from_version IS NULL) AND to_enabled AND (version = 0)) OR (((action)::text = 'ENABLE'::text) AND (from_enabled IS NOT NULL) AND (from_enabled = false) AND (to_enabled = true) AND (from_version IS NOT NULL) AND (from_version >= 0) AND (version = (from_version + 1))) OR (((action)::text = 'DISABLE'::text) AND (from_enabled IS NOT NULL) AND (from_enabled = true) AND (to_enabled = false) AND (from_version IS NOT NULL) AND (from_version >= 0) AND (version = (from_version + 1))))))";
    private final JdbcTemplate jdbc;
    private final String schema;
    public OwnerSchemaCheck(JdbcTemplate jdbc,
            @Value("${spring.jpa.properties.hibernate.default_schema:public}") String schema) {
        if (!schema.matches("[A-Za-z_][A-Za-z0-9_]*")) {
            throw new IllegalArgumentException("Invalid OWNER schema");
        }
        this.jdbc = jdbc;
        this.schema = schema;
    }
    @Override
    public void afterPropertiesSet() {
        try {
            String user = schema + ".app_user", audit = schema + ".owner_account_audit";
            require("select count(*) from pg_catalog.pg_attribute where attrelid=to_regclass(?) and attname='owner_auth_version' "
                    + "and atttypid='bigint'::regtype and attnotnull and not attisdropped", 1, user);
            require("select count(*) from pg_catalog.pg_constraint where conrelid=to_regclass(?) and conname='ck_owner_auth_version' "
                    + "and convalidated and replace(pg_get_constraintdef(oid),' ','')='CHECK((owner_auth_version>=0))'",
                    1, user);
            require("select count(*) from pg_catalog.pg_attrdef d join pg_catalog.pg_attribute a on a.attrelid=d.adrelid and a.attnum=d.adnum "
                    + "where d.adrelid=to_regclass(?) and a.attname='owner_auth_version' and pg_get_expr(d.adbin,d.adrelid) in ('0','0::bigint')",
                    1, user);
            require("select count(*) from pg_catalog.pg_class where oid=to_regclass(?) and relrowsecurity and relkind='r' "
                    + "and relowner=(select relowner from pg_catalog.pg_class where oid=to_regclass(?))", 1, audit,
                    user);
            require("select count(*) from pg_catalog.pg_constraint c where conrelid=to_regclass(?) and conname in "
                    + "('fk_owner_audit_owner','fk_owner_audit_actor') and contype='f' and confrelid=to_regclass(?) "
                    + "and convalidated and confdeltype='a' and confupdtype='a' and not condeferrable and confkey=ARRAY[(select attnum from pg_catalog.pg_attribute where attrelid=c.confrelid and attname='id')] "
                    + "and conkey=ARRAY[(select attnum from pg_catalog.pg_attribute where attrelid=c.conrelid "
                    + "and attname=case c.conname when 'fk_owner_audit_owner' then 'owner_user_id' else 'actor_user_id' end)]",
                    2, audit, user);
            String definition = jdbc.queryForObject(
                    "select pg_get_constraintdef(oid) from pg_catalog.pg_constraint where conrelid=to_regclass(?) "
                            + "and conname='ck_owner_audit_transition' and convalidated",
                    String.class, audit);
            if (definition == null || (!definition.replaceAll("\\s+", "").equals(AUDIT_CHECK.replaceAll("\\s+", ""))
                    && !definition.replaceAll("\\s+", "").equals(RESTORED_AUDIT_CHECK.replaceAll("\\s+", "")))) {
                throw new IllegalStateException("OWNER constraint drift");
            }
            Map<String, String> expected = Map.of("id", "bigint:true", "owner_user_id", "bigint:true", "actor_user_id",
                    "bigint:true", "action", "character varying(16):true", "reason", "character varying(4000):true",
                    "from_enabled", "boolean:false", "to_enabled", "boolean:true", "from_version", "bigint:false",
                    "version", "bigint:true", "occurred_at", "timestamp with time zone:true");
            var columns = jdbc.query(
                    "select attname,format_type(atttypid,atttypmod)||':'||attnotnull::text from pg_catalog.pg_attribute "
                            + "where attrelid=to_regclass(?) and attnum>0 and not attisdropped",
                    rs -> {
                        var m = new HashMap<String, String>();
                        while (rs.next()) {
                            m.put(rs.getString(1),
                                    // PostgreSQL's unspecified timestamp precision and Hibernate's explicit 6
                                    // both store microseconds. Lower precisions/types remain a mismatch.
                                    rs.getString(2).replace("timestamp(6) with time zone:",
                                            "timestamp with time zone:"));
                        }
                        return m;
                    }, audit);
            if (!expected.equals(columns)) {
                throw new IllegalStateException("OWNER column drift");
            }
            require("select count(*) from pg_catalog.pg_constraint c where conrelid=to_regclass(?) and contype='p' "
                    + "and conkey=ARRAY[(select attnum from pg_catalog.pg_attribute where attrelid=c.conrelid and attname='id')]",
                    1, audit);
            require("select count(*) from pg_catalog.pg_attribute where attrelid=to_regclass(?) and attname='id' and attidentity in ('a','d')",
                    1, audit);
            require("select count(*) from pg_catalog.pg_class where oid=to_regclass(?) and relkind='S'", 1,
                    schema + ".owner_account_audit_id_seq");
            require("select count(*) where pg_get_serial_sequence(?, 'id')::regclass=to_regclass(?)", 1, audit,
                    schema + ".owner_account_audit_id_seq");
            require("select count(*) from pg_catalog.pg_index i join pg_catalog.pg_class c on c.oid=i.indexrelid "
                    + "where i.indrelid=to_regclass(?) and c.relname='ix_owner_audit_owner_time' and i.indisvalid and i.indisready and i.indnkeyatts=3 "
                    + "and i.indnatts=3 and i.indpred is null and i.indexprs is null and not i.indisunique "
                    + "and i.indkey[0]=(select attnum from pg_catalog.pg_attribute where attrelid=i.indrelid and attname='owner_user_id') "
                    + "and i.indkey[1]=(select attnum from pg_catalog.pg_attribute where attrelid=i.indrelid and attname='occurred_at') "
                    + "and i.indkey[2]=(select attnum from pg_catalog.pg_attribute where attrelid=i.indrelid and attname='id') "
                    + "and (i.indoption[1]&1)=1 and (i.indoption[2]&1)=1", 1, audit);
            require("select count(*) from pg_catalog.pg_trigger t join pg_catalog.pg_proc p on p.oid=t.tgfoid "
                    + "join pg_catalog.pg_namespace n on n.oid=p.pronamespace join pg_catalog.pg_class c on c.oid=t.tgrelid "
                    + "where t.tgrelid=to_regclass(?) and n.nspname=? and p.proname='owner_audit_immutable' and p.prorettype='trigger'::regtype "
                    + "and not p.prosecdef and p.proowner=c.relowner and p.proconfig=ARRAY['search_path=pg_catalog'] "
                    + "and btrim(replace(p.prosrc,chr(13),''),E' \\n\\t')=? and t.tgenabled in ('O','A') and not t.tgisinternal "
                    + "and ((t.tgname='owner_audit_immutable_rows' and t.tgtype=27) or (t.tgname='owner_audit_immutable_truncate' and t.tgtype=34))",
                    2, audit, schema,
                    "BEGIN\n    RAISE EXCEPTION 'OWNER audit is append-only' USING ERRCODE='23514';\nEND");
            require("select count(*) from pg_catalog.pg_class c cross join lateral aclexplode(coalesce(c.relacl,acldefault('r',c.relowner))) a "
                    + "left join pg_catalog.pg_roles r on r.oid=a.grantee where c.oid=to_regclass(?) "
                    + "and (a.grantee=0 or r.rolname in ('anon','authenticated'))", 0, audit);
            require("select count(*) from pg_catalog.pg_policy where polrelid=to_regclass(?)", 0, audit);
            require("select count(*) from pg_catalog.pg_attribute c cross join lateral aclexplode(c.attacl) a "
                    + "left join pg_catalog.pg_roles r on r.oid=a.grantee where c.attrelid=to_regclass(?) "
                    + "and (a.grantee=0 or r.rolname in ('anon','authenticated'))", 0, audit);
            require("select count(*) from pg_catalog.pg_class c cross join lateral aclexplode(coalesce(c.relacl,acldefault('S',c.relowner))) a "
                    + "left join pg_catalog.pg_roles r on r.oid=a.grantee where c.oid=to_regclass(?) "
                    + "and (a.grantee=0 or r.rolname in ('anon','authenticated'))", 0,
                    schema + ".owner_account_audit_id_seq");
            require("with target as (select to_regclass(?) as tab,to_regclass(?) as seq) select count(*) from pg_catalog.pg_roles r cross join target "
                    + "where r.rolname in ('anon','authenticated') and (has_table_privilege(r.oid,target.tab,'SELECT,INSERT,UPDATE,DELETE,TRUNCATE,REFERENCES,TRIGGER') "
                    + "or has_any_column_privilege(r.oid,target.tab,'SELECT,INSERT,UPDATE,REFERENCES') or has_sequence_privilege(r.oid,target.seq,'USAGE,SELECT,UPDATE'))",
                    0, audit, schema + ".owner_account_audit_id_seq");
        } catch (RuntimeException failure) {
            // Do not leak JDBC URL, credentials or catalog payloads in the startup error.
            throw new IllegalStateException(
                    "OWNER_SCHEMA_NOT_READY: run reviewed explicit OWNER expansion before startup");
        }
    }
    private void require(String sql, int expected, Object... args) {
        if (!Integer.valueOf(expected).equals(jdbc.queryForObject(sql, Integer.class, args))) {
            throw new IllegalStateException("OWNER catalog mismatch");
        }
    }
}
