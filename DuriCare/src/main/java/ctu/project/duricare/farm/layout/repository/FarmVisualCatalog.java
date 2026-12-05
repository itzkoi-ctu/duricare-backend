package ctu.project.duricare.farm.layout.repository;

import java.nio.charset.StandardCharsets;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.farm.layout.config.FarmVisualSettings;
import ctu.project.duricare.farm.layout.exception.FarmVisualFailure;

/** Compare the complete feature catalog to the fixture-generated canonical shape. No repairs. */
@Component
public final class FarmVisualCatalog implements InitializingBean {
    private final FarmVisualDatabase db;
    private final FarmVisualSettings settings;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    public FarmVisualCatalog(FarmVisualDatabase db, FarmVisualSettings settings) {
        this.db = db;
        this.settings = settings;
    }
    @Override
    public void afterPropertiesSet() {
        if (settings.enabled()) {
            try {
                requireReady();
            } catch (RuntimeException missing) {
                throw new IllegalStateException("FARM_VIS_SCHEMA_NOT_READY");
            }
        }
    }
    public void requireReady() {
        try (var in = new ClassPathResource("db/farm-visual-catalog.json").getInputStream()) {
            String expected = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            if (!JSON.readTree(expected).equals(JSON.readTree(capture()))) {
                throw new IllegalStateException();
            }
        } catch (Exception drift) {
            throw new FarmVisualFailure(503, "FV_SCHEMA_NOT_READY");
        }
    }
    public String capture() {
        return db.transaction(true, () -> {
            String ns = db.schema();
            String sql = """
        SELECT jsonb_build_object(
        'tables',(SELECT coalesce(jsonb_agg(jsonb_build_array(c.relname,c.relkind,c.relrowsecurity,c.relforcerowsecurity,
          c.relowner=(SELECT relowner FROM pg_class WHERE oid=to_regclass('__SCHEMA__.farm'))) ORDER BY c.relname),'[]')
          FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='__SCHEMA__' AND c.relname IN ('farm_visual_layout','farm_visual_layout_operation')),
        'columns',(SELECT coalesce(jsonb_agg(jsonb_build_array(c.relname,a.attname,format_type(a.atttypid,a.atttypmod),a.attnotnull,a.attidentity,a.attgenerated,
          pg_get_expr(d.adbin,d.adrelid)) ORDER BY c.relname,a.attnum),'[]') FROM pg_attribute a JOIN pg_class c ON c.oid=a.attrelid JOIN pg_namespace n ON n.oid=c.relnamespace
          LEFT JOIN pg_attrdef d ON d.adrelid=a.attrelid AND d.adnum=a.attnum WHERE n.nspname='__SCHEMA__' AND c.relname IN ('farm_visual_layout','farm_visual_layout_operation') AND a.attnum>0 AND NOT a.attisdropped),
        'constraints',(SELECT coalesce(jsonb_agg(jsonb_build_array(c.relname,k.conname,k.contype,k.convalidated,k.condeferrable,k.condeferred,pg_get_constraintdef(k.oid)) ORDER BY c.relname,k.conname),'[]')
          FROM pg_constraint k JOIN pg_class c ON c.oid=k.conrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='__SCHEMA__' AND c.relname IN ('farm_visual_layout','farm_visual_layout_operation')),
        'indexes',(SELECT coalesce(jsonb_agg(jsonb_build_array(c.relname,x.relname,i.indisvalid,i.indisready,pg_get_indexdef(i.indexrelid)) ORDER BY c.relname,x.relname),'[]')
          FROM pg_index i JOIN pg_class c ON c.oid=i.indrelid JOIN pg_class x ON x.oid=i.indexrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='__SCHEMA__' AND c.relname IN ('farm_visual_layout','farm_visual_layout_operation')),
        'triggers',(SELECT coalesce(jsonb_agg(jsonb_build_array(c.relname,t.tgname,t.tgenabled,pg_get_triggerdef(t.oid)) ORDER BY c.relname,t.tgname),'[]')
          FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='__SCHEMA__' AND c.relname IN ('farm_visual_layout','farm_visual_layout_operation') AND NOT t.tgisinternal),
        'functions',(SELECT coalesce(jsonb_agg(jsonb_build_array(p.proname,pg_get_function_identity_arguments(p.oid),p.prorettype::regtype::text,l.lanname,p.prokind,p.prosecdef,p.proisstrict,p.provolatile,p.proparallel,p.proconfig,
          p.proowner=(SELECT relowner FROM pg_class WHERE oid=to_regclass('__SCHEMA__.farm')),replace(p.prosrc,chr(13),'')) ORDER BY p.proname),'[]')
          FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace JOIN pg_language l ON l.oid=p.prolang WHERE n.nspname='__SCHEMA__' AND p.proname IN ('fv_items_valid','fv_head_step','fv_receipt_immutable','fv_commit_pair')),
        'runtimeAccess',(SELECT count(*)=2 AND bool_and(pg_has_role(current_user,c.relowner,'USAGE')
          AND has_table_privilege(c.oid,'SELECT') AND has_table_privilege(c.oid,'INSERT')
          AND (c.relname<>'farm_visual_layout' OR has_table_privilege(c.oid,'UPDATE')))
          FROM pg_class c WHERE c.oid IN (to_regclass('__SCHEMA__.farm_visual_layout'),to_regclass('__SCHEMA__.farm_visual_layout_operation'))),
        'policies',(SELECT count(*) FROM pg_policy WHERE polrelid IN (to_regclass('__SCHEMA__.farm_visual_layout'),to_regclass('__SCHEMA__.farm_visual_layout_operation'))),
        'browserExposure',(SELECT count(*) FROM pg_roles r WHERE r.rolname IN ('anon','authenticated') AND (
          has_table_privilege(r.oid,'__SCHEMA__.farm_visual_layout','SELECT,INSERT,UPDATE,DELETE,TRUNCATE,REFERENCES,TRIGGER') OR has_any_column_privilege(r.oid,'__SCHEMA__.farm_visual_layout','SELECT,INSERT,UPDATE,REFERENCES') OR
          has_table_privilege(r.oid,'__SCHEMA__.farm_visual_layout_operation','SELECT,INSERT,UPDATE,DELETE,TRUNCATE,REFERENCES,TRIGGER') OR has_any_column_privilege(r.oid,'__SCHEMA__.farm_visual_layout_operation','SELECT,INSERT,UPDATE,REFERENCES') OR
          has_function_privilege(r.oid,'__SCHEMA__.fv_items_valid(jsonb)','EXECUTE') OR has_function_privilege(r.oid,'__SCHEMA__.fv_head_step()','EXECUTE') OR
          has_function_privilege(r.oid,'__SCHEMA__.fv_receipt_immutable()','EXECUTE') OR has_function_privilege(r.oid,'__SCHEMA__.fv_commit_pair()','EXECUTE'))),
        'publicFunctionGrants',(SELECT count(*) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace CROSS JOIN LATERAL aclexplode(coalesce(p.proacl,acldefault('f',p.proowner))) a
          WHERE n.nspname='__SCHEMA__' AND p.proname IN ('fv_items_valid','fv_head_step','fv_receipt_immutable','fv_commit_pair') AND a.grantee=0),
        'publicColumnGrants',(SELECT count(*) FROM pg_attribute c CROSS JOIN LATERAL aclexplode(c.attacl) a
          WHERE c.attrelid IN (to_regclass('__SCHEMA__.farm_visual_layout'),to_regclass('__SCHEMA__.farm_visual_layout_operation')) AND a.grantee=0),
        'publicGrants',(SELECT count(*) FROM pg_class c CROSS JOIN LATERAL aclexplode(coalesce(c.relacl,acldefault('r',c.relowner))) a
          WHERE c.oid IN (to_regclass('__SCHEMA__.farm_visual_layout'),to_regclass('__SCHEMA__.farm_visual_layout_operation')) AND a.grantee=0)
        )::text
        """
                    .replace("__SCHEMA__", ns);
            return db.jdbc().queryForObject(sql, String.class).replace(ns + ".", "__SCHEMA__.");
        });
    }
}
