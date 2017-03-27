package sms;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import sms.db.Database;
import sms.db.Schema;
import sms.domain.Actor;
import sms.domain.Role;

/** A fresh schema on in-memory H2, or on the MySQL database named by MYSQL_TEST_URL. */
public final class TestDb implements AutoCloseable {
    public enum Engine { H2, MYSQL }

    public static final int POOL = 32;
    private static final AtomicInteger NAMES = new AtomicInteger();

    public final Database db;
    private int sequence;
    private Long instructorId;

    private TestDb(Database db) {
        this.db = db;
    }

    /** Removes every table from the MySQL test database, so a setup can start from nothing. */
    public static void drop() {
        try (Database db = open(Engine.MYSQL); Connection c = db.dataSource().getConnection()) {
            dropTables(c);
            c.commit();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void dropTables(Connection c) throws SQLException {
        try (Statement s = c.createStatement()) {
            for (String table : new String[] {"audit_log", "enrolment", "section", "term", "prerequisite",
                    "course", "app_user", "student", "schema_version"}) {
                s.execute("DROP TABLE IF EXISTS " + table);
            }
        }
    }

    private static Database open(Engine engine) {
        if (engine == Engine.H2) {
            String url = "jdbc:h2:mem:t" + NAMES.incrementAndGet()
                    + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;LOCK_TIMEOUT=2000;DB_CLOSE_DELAY=-1";
            return Database.open(url, "sa", "", POOL, 30_000);
        }
        String url = System.getenv("MYSQL_TEST_URL");
        // Tables are dropped, so never point this at anything but a throwaway database.
        if (!url.split("\\?")[0].endsWith("_test")) {
            throw new IllegalStateException("MYSQL_TEST_URL must name a database ending in _test");
        }
        return Database.open(url, System.getenv("MYSQL_TEST_USER"), System.getenv("MYSQL_TEST_PASSWORD"), POOL, 30_000);
    }

    public static TestDb create(Engine engine) {
        Database db = open(engine);
        TestDb test = new TestDb(db);
        try (Connection c = db.dataSource().getConnection()) {
            dropTables(c);
            c.setAutoCommit(true);
            Schema.createTables(c);
            Schema.markComplete(c);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
        return test;
    }

    public long insert(String sql, Object... args) {
        try (Connection c = db.dataSource().getConnection();
                PreparedStatement p = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            bind(p, args);
            p.executeUpdate();
            c.commit();
            try (ResultSet keys = p.getGeneratedKeys()) {
                return keys.next() ? keys.getLong(1) : 0;
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    public void update(String sql, Object... args) {
        try (Connection c = db.dataSource().getConnection(); PreparedStatement p = c.prepareStatement(sql)) {
            bind(p, args);
            p.executeUpdate();
            c.commit();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    public long number(String sql, Object... args) {
        try (Connection c = db.dataSource().getConnection(); PreparedStatement p = c.prepareStatement(sql)) {
            bind(p, args);
            try (ResultSet r = p.executeQuery()) {
                r.next();
                long value = r.getLong(1);
                c.commit();
                return value;
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The first column of every row, in the order the query gives. */
    public List<String> strings(String sql, Object... args) {
        try (Connection c = db.dataSource().getConnection(); PreparedStatement p = c.prepareStatement(sql)) {
            bind(p, args);
            try (ResultSet r = p.executeQuery()) {
                List<String> values = new ArrayList<>();
                while (r.next()) {
                    values.add(r.getString(1));
                }
                c.commit();
                return values;
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void bind(PreparedStatement p, Object[] args) throws SQLException {
        for (int i = 0; i < args.length; i++) {
            p.setObject(i + 1, args[i]);
        }
    }

    public long student() {
        int n = ++sequence;
        return insert("INSERT INTO student (student_number, full_name, email) VALUES (?, ?, ?)",
                "s" + n, "Student " + n, "s" + n + "@example.test");
    }

    public long user(String username, String hash, Role role, Long studentId) {
        return insert("INSERT INTO app_user (username, password_hash, role, student_id) VALUES (?, ?, ?, ?)",
                username, hash, role.name(), studentId);
    }

    public long course(String code) {
        return insert("INSERT INTO course (code, title, credits) VALUES (?, ?, 3)", code, "Course " + code);
    }

    public long term(boolean open) {
        int n = ++sequence;
        return insert("INSERT INTO term (code, starts_on, enrolment_open) VALUES (?, '2017-01-09', ?)", "T" + n, open);
    }

    public long section(long courseId, long termId, int capacity) {
        if (instructorId == null) {
            instructorId = user("teacher", "x", Role.INSTRUCTOR, null);
        }
        long sectionNo = number("SELECT COUNT(*) FROM section WHERE course_id = ? AND term_id = ?", courseId, termId) + 1;
        return insert("INSERT INTO section (course_id, term_id, section_no, instructor_id, capacity, seats_taken)"
                + " VALUES (?, ?, ?, ?, ?, 0)", courseId, termId, sectionNo, instructorId, capacity);
    }

    /** An open-term section of a new course. */
    public long openSection(int capacity) {
        return section(course("C" + ++sequence), term(true), capacity);
    }

    public static Actor as(long studentId) {
        return new Actor(studentId, Role.STUDENT, studentId);
    }

    public long activeRows(long sectionId) {
        return number("SELECT COUNT(*) FROM enrolment WHERE section_id = ? AND status = 'ENROLLED'", sectionId);
    }

    public long seatsTaken(long sectionId) {
        return number("SELECT seats_taken FROM section WHERE id = ?", sectionId);
    }

    @Override
    public void close() {
        db.close();
    }
}
