package sms.db;

import java.sql.SQLException;
import java.util.Map;
import java.util.Set;

/** The few places where the two engines differ: connection settings and error classification. */
public enum Dialect {
    // H2: 40001 deadlock, 50200 lock timeout. It takes LOCK_TIMEOUT in the URL, and the file has no network.
    H2(Set.of(40001, 50200), null, Map.of()),
    // MySQL: 1213 deadlock, 1205 lock wait timeout, which leaves the transaction open. Connector/J waits for
    // an unresponsive server for ever unless told otherwise. socketTimeout bounds each single wait for an
    // answer, not a whole request: a 5,000-row import is thousands of short exchanges.
    MYSQL(Set.of(1213, 1205), "SET SESSION innodb_lock_wait_timeout = 2",
            Map.of("connectTimeout", "3000", "socketTimeout", "10000"));

    private final Set<Integer> retryableCodes;
    private final String sessionSql;
    private final Map<String, String> driverSettings;

    Dialect(Set<Integer> retryableCodes, String sessionSql, Map<String, String> driverSettings) {
        this.retryableCodes = retryableCodes;
        this.sessionSql = sessionSql;
        this.driverSettings = driverSettings;
    }

    public static Dialect of(String jdbcUrl) {
        return jdbcUrl.startsWith("jdbc:mysql:") ? MYSQL : H2;
    }

    /** Deadlock or lock wait timeout: the whole transaction may be run again. */
    public boolean isRetryable(SQLException e) {
        return retryableCodes.contains(e.getErrorCode());
    }

    String sessionSql() {
        return sessionSql;
    }

    /** Set on every connection, whatever the URL leaves out. */
    Map<String, String> driverSettings() {
        return driverSettings;
    }
}
