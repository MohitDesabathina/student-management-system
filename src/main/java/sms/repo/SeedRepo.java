package sms.repo;

import java.sql.Connection;
import java.sql.SQLException;

/** Inserts used only while creating the demo data. */
public final class SeedRepo {
    private SeedRepo() {
    }

    public static long student(Connection c, String number, String name, String email) throws SQLException {
        return Sql.insert(c, "INSERT INTO student (student_number, full_name, email) VALUES (?, ?, ?)",
                number, name, email);
    }

    public static long user(Connection c, String username, String hash, String role, Long studentId)
            throws SQLException {
        return Sql.insert(c, "INSERT INTO app_user (username, password_hash, role, student_id) VALUES (?, ?, ?, ?)",
                username, hash, role, studentId);
    }

    public static long course(Connection c, String code, String title, int credits) throws SQLException {
        return Sql.insert(c, "INSERT INTO course (code, title, credits) VALUES (?, ?, ?)", code, title, credits);
    }

    public static void prerequisite(Connection c, long courseId, long requiredId, String minPoints)
            throws SQLException {
        Sql.update(c, "INSERT INTO prerequisite (course_id, required_course_id, min_points) VALUES (?, ?, ?)",
                courseId, requiredId, new java.math.BigDecimal(minPoints));
    }

    public static long term(Connection c, String code, java.time.LocalDate startsOn, boolean open)
            throws SQLException {
        return Sql.insert(c, "INSERT INTO term (code, starts_on, enrolment_open) VALUES (?, ?, ?)",
                code, java.sql.Date.valueOf(startsOn), open);
    }

    public static long section(Connection c, long courseId, long termId, int sectionNo, long instructorId,
            int capacity, int seatsTaken) throws SQLException {
        return Sql.insert(c, "INSERT INTO section (course_id, term_id, section_no, instructor_id, capacity,"
                + " seats_taken) VALUES (?, ?, ?, ?, ?, ?)",
                courseId, termId, sectionNo, instructorId, capacity, seatsTaken);
    }

    public static void enrolment(Connection c, long studentId, long sectionId, String grade) throws SQLException {
        Sql.update(c, "INSERT INTO enrolment (student_id, section_id, status, grade) VALUES (?, ?, 'ENROLLED', ?)",
                studentId, sectionId, grade);
    }
}
