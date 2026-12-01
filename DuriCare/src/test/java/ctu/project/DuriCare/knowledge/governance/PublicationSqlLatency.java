package ctu.project.DuriCare.knowledge.governance;

import org.springframework.jdbc.datasource.DelegatingDataSource;
import javax.sql.DataSource;
import java.lang.reflect.*;
import java.sql.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Synthetic per-SQL latency only; never a measurement of hosted PostgreSQL. */
final class PublicationSqlLatency extends DelegatingDataSource {
    final AtomicInteger statements = new AtomicInteger();
    private final long delayMillis;
    PublicationSqlLatency(DataSource target, long delayMillis) {
        super(target);
        this.delayMillis = delayMillis;
    }
    @Override public Connection getConnection() throws SQLException { return wrap(super.getConnection()); }
    @Override public Connection getConnection(String user, String password) throws SQLException {
        return wrap(super.getConnection(user, password));
    }
    private Connection wrap(Connection target) {
        return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(), new Class<?>[]{Connection.class},
                (proxy, method, args) -> {
                    Object result = invoke(target, method, args);
                    if (result instanceof Statement statement) {
                        Class<?> type = statement instanceof CallableStatement ? CallableStatement.class
                                : statement instanceof PreparedStatement ? PreparedStatement.class : Statement.class;
                        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (p, m, a) -> {
                            if (m.getName().startsWith("execute")) {
                                statements.incrementAndGet();
                                if (delayMillis > 0) Thread.sleep(delayMillis);
                            }
                            return invoke(statement, m, a);
                        });
                    }
                    return result;
                });
    }
    private static Object invoke(Object target, Method method, Object[] args) throws Throwable {
        try { return method.invoke(target, args); }
        catch (InvocationTargetException failure) { throw failure.getCause(); }
    }
}
