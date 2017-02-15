package sms.db;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;
import javax.sql.DataSource;

public final class Database implements AutoCloseable {
    private final HikariDataSource pool;
    private final Dialect dialect;

    private Database(HikariDataSource pool, Dialect dialect) {
        this.pool = pool;
        this.dialect = dialect;
    }

    public static Database open(String url, String user, String password, int poolSize, long connectionTimeoutMs) {
        Dialect dialect = Dialect.of(url);
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(url);
        config.setUsername(user);
        config.setPassword(password);
        config.setMaximumPoolSize(poolSize);
        config.setConnectionTimeout(connectionTimeoutMs);
        config.setAutoCommit(false);
        config.setTransactionIsolation("TRANSACTION_READ_COMMITTED");
        config.setConnectionInitSql(dialect.sessionSql());
        dialect.driverSettings().forEach(config::addDataSourceProperty);
        return new Database(new HikariDataSource(config), dialect);
    }

    /**
     * Connects once without a pool. A start that cannot reach the database is then reported once by the
     * caller, and the pool keeps its own warnings for the time the app runs.
     */
    public static void probe(String url, String user, String password) throws SQLException {
        Properties properties = new Properties();
        properties.putAll(Dialect.of(url).driverSettings());
        properties.setProperty("user", user);
        properties.setProperty("password", password);
        DriverManager.getConnection(url, properties).close();
    }

    public Tx tx() {
        return new Tx(pool, dialect);
    }

    public DataSource dataSource() {
        return pool;
    }

    public Dialect dialect() {
        return dialect;
    }

    @Override
    public void close() {
        pool.close();
    }
}
