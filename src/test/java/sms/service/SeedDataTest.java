package sms.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import org.junit.jupiter.api.Test;
import sms.TestDb;

class SeedDataTest {
    protected TestDb.Engine engine() {
        return TestDb.Engine.H2;
    }

    @Test
    void seedsTheDataPlanOnceAndKeepsCountersConsistent() throws SQLException {
        try (TestDb t = TestDb.create(engine())) {
            try (Connection c = t.db.dataSource().getConnection(); Statement s = c.createStatement()) {
                for (String table : new String[] {"audit_log", "enrolment", "section", "term", "prerequisite",
                        "course", "app_user", "student", "schema_version"}) {
                    s.execute("DROP TABLE " + table);
                }
                c.commit();
            }
            PasswordHasher hasher = new PasswordHasher(10);

            Map<String, String> logins = SeedData.initialise(t.db, hasher, created -> { });

            assertEquals(206, logins.size());
            assertEquals(200, t.number("SELECT COUNT(*) FROM student"));
            assertEquals(5, t.number("SELECT COUNT(*) FROM app_user WHERE role = 'INSTRUCTOR'"));
            assertEquals(1, t.number("SELECT COUNT(*) FROM app_user WHERE role = 'ADMIN'"));
            assertEquals(12, t.number("SELECT COUNT(*) FROM course"));
            assertEquals(20, t.number("SELECT COUNT(*) FROM section"));
            assertEquals(1, t.number("SELECT COUNT(*) FROM term WHERE enrolment_open"));
            assertEquals(1, t.number("SELECT COUNT(*) FROM term WHERE NOT enrolment_open"));
            assertTrue(t.number("SELECT COUNT(*) FROM prerequisite") >= 5);
            assertEquals(1, t.number("SELECT COUNT(*) FROM section s JOIN term m ON m.id = s.term_id"
                    + " WHERE m.enrolment_open AND s.capacity - s.seats_taken = 1"));
            assertEquals(0, t.number("SELECT COUNT(*) FROM section s WHERE s.seats_taken <> (SELECT COUNT(*)"
                    + " FROM enrolment e WHERE e.section_id = s.id AND e.status = 'ENROLLED')"));
            // The first ten students have nothing in the open term, so the demo has room to act.
            assertEquals(0, t.number("SELECT COUNT(*) FROM enrolment e JOIN section s ON s.id = e.section_id"
                    + " JOIN term m ON m.id = s.term_id JOIN student st ON st.id = e.student_id"
                    + " WHERE m.enrolment_open AND st.student_number <= 's0010'"));

            assertTrue(SeedData.initialise(t.db, hasher, created -> {
                throw new AssertionError("no passwords are made for data that exists");
            }).isEmpty(), "second setup must not overwrite");
            assertEquals(200, t.number("SELECT COUNT(*) FROM student"));
        }
    }
}
