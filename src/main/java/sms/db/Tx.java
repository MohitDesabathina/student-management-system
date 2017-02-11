package sms.db;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLNonTransientConnectionException;
import java.sql.SQLRecoverableException;
import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.function.LongConsumer;
import java.util.function.LongSupplier;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The only code that opens, commits or rolls back a transaction. A deadlock or lock timeout runs the
 * whole unit again, reads and checks included, so the work must have no effects outside the database.
 */
public final class Tx {
    @FunctionalInterface
    public interface Work<T> {
        T run(Connection c) throws SQLException;
    }

    private static final Logger LOG = LoggerFactory.getLogger(Tx.class);
    private static final int MAX_ATTEMPTS = 4;
    private static final long FIRST_BACKOFF_MILLIS = 20;
    private static final long NO_NEW_ATTEMPT_AFTER_NANOS = Duration.ofSeconds(5).toNanos();

    private final DataSource dataSource;
    private final Dialect dialect;
    private final LongSupplier nanoTime;
    private final LongConsumer sleepMillis;
    private final Consumer<SQLException> onRetry;

    public Tx(DataSource dataSource, Dialect dialect) {
        this(dataSource, dialect, System::nanoTime, Tx::sleep, e -> { });
    }

    /** Time, sleeping and retry notice are injectable for tests. */
    public Tx(DataSource dataSource, Dialect dialect, LongSupplier nanoTime, LongConsumer sleepMillis,
            Consumer<SQLException> onRetry) {
        this.dataSource = dataSource;
        this.dialect = dialect;
        this.nanoTime = nanoTime;
        this.sleepMillis = sleepMillis;
        this.onRetry = onRetry;
    }

    public <T> T run(Work<T> work) {
        long started = nanoTime.getAsLong();
        for (int attempt = 1; ; attempt++) {
            try {
                return attempt(work, attempt);
            } catch (SQLException e) {
                if (connectionLost(e)) {
                    // Nothing was committed: a loss during commit is reported separately.
                    throw new UnavailableException(attempt, e);
                }
                if (!dialect.isRetryable(e)) {
                    throw new DatabaseException(e);
                }
                if (attempt == MAX_ATTEMPTS || nanoTime.getAsLong() - started >= NO_NEW_ATTEMPT_AFTER_NANOS) {
                    throw new BusyException(attempt, e);
                }
                LOG.warn("retry attempt={} sqlState={} errorCode={}", attempt, e.getSQLState(), e.getErrorCode());
                onRetry.accept(e);
                long limit = FIRST_BACKOFF_MILLIS << (attempt - 1);
                sleepMillis.accept(ThreadLocalRandom.current().nextLong(limit + 1));
                if (Thread.currentThread().isInterrupted()
                        || nanoTime.getAsLong() - started >= NO_NEW_ATTEMPT_AFTER_NANOS) {
                    throw new BusyException(attempt, e);
                }
            }
        }
    }

    private <T> T attempt(Work<T> work, int attempt) throws SQLException {
        try (Connection c = connect(attempt)) {
            T result;
            try {
                result = work.run(c);
            } catch (SQLException | RuntimeException | Error e) {
                rollback(c, e);
                throw e;
            }
            commit(c, attempt);
            return result;
        }
    }

    private Connection connect(int attempt) {
        try {
            Connection c = dataSource.getConnection();
            c.setAutoCommit(false);
            return c;
        } catch (SQLException e) {
            throw new UnavailableException(attempt, e);
        }
    }

    private void commit(Connection c, int attempt) throws SQLException {
        try {
            c.commit();
        } catch (SQLException e) {
            rollback(c, e);
            if (connectionLost(e)) {
                throw new UnknownOutcomeException(attempt, e);
            }
            throw e;
        }
    }

    /** Always before a retry: a MySQL lock wait timeout undoes only the statement. */
    private static void rollback(Connection c, Throwable cause) {
        try {
            c.rollback();
        } catch (SQLException e) {
            cause.addSuppressed(e);
        }
    }

    private static boolean connectionLost(SQLException e) {
        return e instanceof SQLRecoverableException || e instanceof SQLNonTransientConnectionException
                || e.getSQLState() != null && e.getSQLState().startsWith("08");
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            // The caller sees the flag and gives up.
            Thread.currentThread().interrupt();
        }
    }
}
