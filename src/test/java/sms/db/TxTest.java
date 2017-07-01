package sms.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import sms.CapturedLog;
import sms.FaultyDataSource;
import sms.TestDb;

class TxTest {
    private final AtomicInteger attempts = new AtomicInteger();
    private final AtomicLong now = new AtomicLong();
    private final List<Long> sleeps = new ArrayList<>();
    private TestDb t;

    @BeforeEach
    void setUp() {
        t = TestDb.create(TestDb.Engine.H2);
    }

    @AfterEach
    void tearDown() {
        t.close();
    }

    private Tx tx(DataSource source) {
        return new Tx(source, Dialect.H2, now::get, sleeps::add, e -> { });
    }

    private Tx tx() {
        return tx(t.db.dataSource());
    }

    private static SQLException deadlock() {
        return new SQLException("deadlock", "40001", 40001);
    }

    @Test
    void theFourContentionSignalsAreRetryableAndNothingElseIs() {
        assertTrue(Dialect.H2.isRetryable(deadlock()));
        assertTrue(Dialect.H2.isRetryable(new SQLException("lock timeout", "HYT00", 50200)));
        assertTrue(Dialect.MYSQL.isRetryable(new SQLException("deadlock", "40001", 1213)));
        assertTrue(Dialect.MYSQL.isRetryable(new SQLException("lock wait", "HY000", 1205)));
        assertEquals(false, Dialect.H2.isRetryable(new SQLException("duplicate", "23505", 23505)));
        assertEquals(false, Dialect.MYSQL.isRetryable(new SQLException("duplicate", "23000", 1062)));
    }

    @Test
    void theWholeUnitRunsAgainAfterADeadlockAndTheFailedAttemptIsRolledBack() {
        tx().run(c -> {
            try (Statement s = c.createStatement()) {
                s.executeUpdate("INSERT INTO course (code, title, credits) VALUES ('X" + attempts.get() + "', 'x', 1)");
            }
            if (attempts.incrementAndGet() < 3) {
                throw deadlock();
            }
            return null;
        });

        assertEquals(3, attempts.get());
        assertEquals(1, t.number("SELECT COUNT(*) FROM course"));
    }

    @Test
    void givesUpAfterFourAttemptsWithGrowingBackoff() {
        assertThrows(BusyException.class, () -> tx().run(c -> {
            attempts.incrementAndGet();
            throw deadlock();
        }));

        assertEquals(4, attempts.get());
        assertEquals(3, sleeps.size());
        assertTrue(sleeps.get(0) <= 20 && sleeps.get(1) <= 40 && sleeps.get(2) <= 80, sleeps.toString());
    }

    @Test
    void startsNoNewAttemptAfterFiveSeconds() {
        assertThrows(BusyException.class, () -> tx().run(c -> {
            attempts.incrementAndGet();
            now.addAndGet(3_000_000_000L);
            throw deadlock();
        }));

        assertEquals(2, attempts.get());
    }

    @Test
    void otherFailuresAreNotRetried() {
        assertThrows(DatabaseException.class, () -> tx().run(c -> {
            attempts.incrementAndGet();
            throw new SQLException("syntax", "42000", 42000);
        }));

        assertEquals(1, attempts.get());
    }

    @Test
    void aConnectionLostDuringCommitIsReportedAsUnknownAndNotRetried() {
        DataSource broken = FaultyDataSource.failingCommit(t.db.dataSource(),
                new SQLException("link lost", "08S01", 0));

        assertThrows(UnknownOutcomeException.class, () -> tx(broken).run(c -> attempts.incrementAndGet()));

        assertEquals(1, attempts.get());
    }

    @Test
    @SuppressWarnings("try") // the connection is held only to use up the pool
    void anExhaustedPoolIsUnavailableNotAServerError() throws SQLException {
        try (Database small = Database.open("jdbc:h2:mem:pool;DB_CLOSE_DELAY=-1", "sa", "", 1, 250);
                var held = small.dataSource().getConnection()) {
            assertThrows(UnavailableException.class, () -> small.tx().run(c -> null));
        }
    }

    @Test
    void aConnectionLostByAStatementIsUnavailableAndNotRetried() {
        assertThrows(UnavailableException.class, () -> tx().run(c -> {
            attempts.incrementAndGet();
            throw new SQLException("link lost", "08S01", 0);
        }));

        assertEquals(1, attempts.get());
    }

    /** The pool also rolls back when a connection is returned, which would hide a missing rollback here. */
    @Test
    void aFailedAttemptIsRolledBackBeforeTheConnectionIsClosed() {
        List<String> calls = new ArrayList<>();
        java.sql.Connection connection = (java.sql.Connection) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {java.sql.Connection.class}, (self, method, args) -> {
                    calls.add(method.getName());
                    return null;
                });
        DataSource unpooled = (DataSource) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {DataSource.class}, (self, method, args) -> connection);

        tx(unpooled).run(c -> {
            if (attempts.incrementAndGet() == 1) {
                throw deadlock();
            }
            return null;
        });

        assertEquals(List.of("setAutoCommit", "rollback", "close", "setAutoCommit", "commit", "close"), calls);
    }

    @Test
    void everyRetryIsLoggedWithItsAttemptAndSqlStateButNotTheMessage() {
        try (CapturedLog log = new CapturedLog()) {
            assertThrows(BusyException.class, () -> tx().run(c -> {
                throw new SQLException("row of jane@example.test", "40001", 40001);
            }));

            List<String> retries = log.lines().stream().filter(line -> line.contains("retry ")).toList();
            assertEquals(3, retries.size(), log.lines().toString());
            for (int i = 0; i < 3; i++) {
                assertTrue(retries.get(i).contains("retry attempt=" + (i + 1) + " sqlState=40001 errorCode=40001"),
                        retries.get(i));
            }
            assertEquals(false, log.lines().toString().contains("jane"));
        }
    }
}
