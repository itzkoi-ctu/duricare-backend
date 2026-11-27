package ctu.project.DuriCare.device.source;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Set;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.*;
import org.springframework.transaction.support.TransactionTemplate;

/** Same JPA/JDBC manager and connection. No session locks, DDL or external work. */
@Component
public class ZoneSourceDatabase {
    final JdbcTemplate jdbc;
    private final DataSource source;
    private final PlatformTransactionManager manager;
    final String appSchema, receiptSchema;
    @Autowired public ZoneSourceDatabase(DataSource source,PlatformTransactionManager manager,SourceSchemaCheck schema) {
        this(source,manager,schema.schema(),"duricare_source_ops");
    }
    public ZoneSourceDatabase(DataSource source,PlatformTransactionManager manager,String appSchema,String receiptSchema) {
        for (String s:new String[]{appSchema,receiptSchema}) if(s==null||!s.matches("[a-z_][a-z0-9_]{0,62}")) throw new IllegalArgumentException("ZS_SCHEMA_INVALID");
        this.source=source;this.jdbc=new JdbcTemplate(source);this.manager=manager;this.appSchema=appSchema;this.receiptSchema=receiptSchema;
    }
    String app(String table) {
        if(!Set.of("app_user","zone","sensor","source_provider","source_node","source_stream","source_assignment","sensor_reading","iotlab_stream_mapping","iotlab_mapping_progress").contains(table)) throw new IllegalArgumentException("ZS_TABLE_INVALID");
        return appSchema+"."+table;
    }
    String receipts() { return receiptSchema+".operation"; }
    void requirePoolBound() {
        try {
            var pool=source instanceof com.zaxxer.hikari.HikariDataSource h?h:source.unwrap(com.zaxxer.hikari.HikariDataSource.class);
            if(pool==null||pool.getConnectionTimeout()>5000||pool.getConnectionTimeout()<=0)throw new ZoneSourceFailure(503,"ZS_SCHEMA_NOT_READY");
        } catch(SQLException e){throw new ZoneSourceFailure(503,"ZS_SCHEMA_NOT_READY");}
    }
    void isolation() {
        Boolean correct=jdbc.execute((ConnectionCallback<Boolean>) c -> !c.getAutoCommit() && c.getTransactionIsolation()==Connection.TRANSACTION_READ_COMMITTED);
        if(!Boolean.TRUE.equals(correct)) throw new ZoneSourceFailure(503,"ZS_STORE_UNAVAILABLE");
    }
    Object transactionResource() {
        if (!org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())
            throw new ZoneSourceFailure(503,"ZS_STORE_UNAVAILABLE");
        Object resource=org.springframework.transaction.support.TransactionSynchronizationManager.getResource(source);
        if(resource==null)throw new ZoneSourceFailure(503,"ZS_STORE_UNAVAILABLE");
        return resource;
    }
    void routingLimits() {
        isolation();
        jdbc.queryForMap("SELECT set_config('lock_timeout','2s',true) AS lock_timeout, set_config('statement_timeout','5s',true) AS statement_timeout");
    }
    <T>T transaction(boolean readOnly,Supplier<T> work) {
        requirePoolBound();
        var tx=new TransactionTemplate(manager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        tx.setReadOnly(readOnly);tx.setTimeout(10);
        try {
            return tx.execute(status->{
                isolation();
                jdbc.queryForMap("SELECT set_config('lock_timeout','2s',true) AS lock_timeout, set_config('statement_timeout','5s',true) AS statement_timeout, set_config('idle_in_transaction_session_timeout','10s',true) AS idle_timeout");
                return work.get();
            });
        } catch(org.springframework.dao.DataAccessException|TransactionException|jakarta.persistence.PersistenceException failure) {
            ZoneSourceSqlDiagnostics.reportStoreFailure(failure);
            for(Throwable t=failure;t!=null;t=t.getCause()) if(t instanceof SQLException sql) {
                String state=sql.getSQLState();
                if("23505".equals(state)) throw ZoneSourceFailure.conflict("ZS_IDENTITY_CONFLICT");
                if(state!=null&&Set.of("42P01","42703","42883","3F000","42501").contains(state)) throw new ZoneSourceFailure(503,"ZS_SCHEMA_NOT_READY");
                if(state!=null&&state.startsWith("23")) throw ZoneSourceFailure.conflict("ZS_ASSIGNMENT_CONFLICT");
            }
            throw new ZoneSourceFailure(503,"ZS_STORE_UNAVAILABLE");
        }
    }
}
