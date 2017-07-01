package sms;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.sql.DataSource;

/** Real connections whose commit always fails with the given error. */
public final class FaultyDataSource {
    private FaultyDataSource() {
    }

    public static DataSource failingCommit(DataSource real, SQLException failure) {
        return proxy(DataSource.class, (self, method, args) -> {
            Object result = call(real, method, args);
            if (!(result instanceof Connection connection)) {
                return result;
            }
            return proxy(Connection.class, (p, m, a) -> {
                if (m.getName().equals("commit")) {
                    throw failure;
                }
                return call(connection, m, a);
            });
        });
    }

    /**
     * Real connections that run {@code action} once, straight after the first query whose SQL holds
     * {@code fragment}, as a commit from elsewhere landing at that moment would.
     */
    public static DataSource afterFirstQuery(DataSource real, String fragment, Runnable action) {
        AtomicBoolean done = new AtomicBoolean();
        return proxy(DataSource.class, (self, method, args) -> {
            Object result = call(real, method, args);
            if (!(result instanceof Connection connection)) {
                return result;
            }
            return proxy(Connection.class, (p, m, a) -> {
                Object made = call(connection, m, a);
                if (!(made instanceof PreparedStatement statement) || !((String) a[0]).contains(fragment)) {
                    return made;
                }
                return proxy(PreparedStatement.class, (s, sm, sa) -> {
                    Object answer = call(statement, sm, sa);
                    if (sm.getName().equals("executeQuery") && done.compareAndSet(false, true)) {
                        action.run();
                    }
                    return answer;
                });
            });
        });
    }

    private static Object call(Object target, Method method, Object[] args) throws Throwable {
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }

    private static <T> T proxy(Class<T> type, java.lang.reflect.InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, handler));
    }
}
