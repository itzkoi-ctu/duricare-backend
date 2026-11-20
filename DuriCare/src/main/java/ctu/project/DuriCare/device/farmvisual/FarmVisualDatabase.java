package ctu.project.DuriCare.device.farmvisual;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.function.Supplier;

@Component
public final class FarmVisualDatabase {
    final JdbcTemplate jdbc;
    final String schema;
    private final JdbcTransactionManager manager;
    public FarmVisualDatabase(DataSource source,
        @Value("${spring.jpa.properties.hibernate.default_schema:public}") String schema) {
        if(schema==null||!schema.matches("[a-z_][a-z0-9_]{0,62}"))
            throw new IllegalArgumentException("FARM_VIS_SCHEMA_INVALID");
        this.schema=schema;this.jdbc=new JdbcTemplate(source);this.manager=new JdbcTransactionManager(source);
    }
    public String table(String name) {
        if(!java.util.Set.of("farm_visual_layout","farm_visual_layout_operation","farm","zone","tree","app_user").contains(name))
            throw new IllegalArgumentException("FARM_VIS_TABLE_INVALID");
        return schema+"."+name;
    }
    public <T>T transaction(boolean readOnly,Supplier<T> work) {
        var tx=new TransactionTemplate(manager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.setIsolationLevel(readOnly?TransactionDefinition.ISOLATION_REPEATABLE_READ:TransactionDefinition.ISOLATION_READ_COMMITTED);
        tx.setReadOnly(readOnly);tx.setTimeout(10);
        try {
            return tx.execute(status->{
                jdbc.execute("SET LOCAL search_path=pg_catalog");
                jdbc.execute("SET LOCAL lock_timeout='2s'");
                jdbc.execute("SET LOCAL statement_timeout='5s'");
                jdbc.execute("SET LOCAL idle_in_transaction_session_timeout='10s'");
                return work.get();
            });
        } catch(org.springframework.dao.DataAccessException|org.springframework.transaction.TransactionException unavailable) {
            for(Throwable cause=unavailable;cause!=null;cause=cause.getCause()) {
                if(cause instanceof java.sql.SQLException sql && java.util.Set.of("42P01","42703","42883").contains(sql.getSQLState()))
                    throw new FarmVisualFailure(503,"FV_SCHEMA_NOT_READY");
            }
            throw new FarmVisualFailure(503,"FV_STORE_BUSY");
        }
    }
}
