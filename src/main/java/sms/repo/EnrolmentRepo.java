package sms.repo;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public final class EnrolmentRepo {
    public record Row(long id, long studentId, long sectionId, boolean enrolled, String grade) {
    }

    private static final String COLUMNS = "SELECT id, student_id, section_id, status, grade FROM enrolment";

    public record Member(long enrolmentId, long studentId, String studentNumber, String fullName, String grade) {
    }

    /** An active enrolment with its course, as a transcript shows it. */
    public record Course(String termCode, String code, int sectionNo, String title, int credits, String grade) {
    }

    private EnrolmentRepo() {
    }

    public static Optional<Row> lock(Connection c, long studentId, long sectionId) throws SQLException {
        return Sql.one(c, EnrolmentRepo::map,
                COLUMNS + " WHERE student_id = ? AND section_id = ? FOR UPDATE", studentId, sectionId);
    }

    /** Re-enrolling after a drop reuses the row. */
    public static long enrol(Connection c, long studentId, long sectionId, Optional<Row> existing)
            throws SQLException {
        if (existing.isPresent()) {
            Sql.update(c, "UPDATE enrolment SET status = 'ENROLLED' WHERE id = ?", existing.get().id());
            return existing.get().id();
        }
        return Sql.insert(c, "INSERT INTO enrolment (student_id, section_id, status) VALUES (?, ?, 'ENROLLED')",
                studentId, sectionId);
    }

    /** Active enrolments of one section, by student number. */
    public static List<Member> members(Connection c, long sectionId) throws SQLException {
        return Sql.list(c, r -> new Member(r.getLong(1), r.getLong(2), r.getString(3), r.getString(4), r.getString(5)),
                "SELECT e.id, s.id, s.student_number, s.full_name, e.grade FROM enrolment e"
                        + " JOIN student s ON s.id = e.student_id"
                        + " WHERE e.section_id = ? AND e.status = 'ENROLLED' ORDER BY s.student_number",
                sectionId);
    }

    /** A student's enrolled courses, oldest term first. Dropped ones are left out. */
    public static List<Course> courses(Connection c, long studentId) throws SQLException {
        return Sql.list(c, r -> new Course(r.getString(1), r.getString(2), r.getInt(3), r.getString(4), r.getInt(5),
                        r.getString(6)),
                "SELECT t.code, c.code, s.section_no, c.title, c.credits, e.grade FROM enrolment e"
                        + " JOIN section s ON s.id = e.section_id JOIN course c ON c.id = s.course_id"
                        + " JOIN term t ON t.id = s.term_id"
                        + " WHERE e.student_id = ? AND e.status = 'ENROLLED' ORDER BY t.starts_on, t.code, c.code",
                studentId);
    }

    public static void setGrade(Connection c, long id, String grade) throws SQLException {
        Sql.update(c, "UPDATE enrolment SET grade = ? WHERE id = ?", grade, id);
    }

    public static Optional<Row> find(Connection c, long id) throws SQLException {
        return Sql.one(c, EnrolmentRepo::map, COLUMNS + " WHERE id = ?", id);
    }

    public static void drop(Connection c, long id) throws SQLException {
        Sql.update(c, "UPDATE enrolment SET status = 'DROPPED' WHERE id = ?", id);
    }

    public static boolean hasActiveInCourse(Connection c, long studentId, long courseId, long termId)
            throws SQLException {
        return Sql.one(c, r -> r.getLong(1), "SELECT e.id FROM enrolment e JOIN section s ON s.id = e.section_id"
                        + " WHERE e.student_id = ? AND e.status = 'ENROLLED' AND s.course_id = ? AND s.term_id = ?",
                studentId, courseId, termId).isPresent();
    }

    private static Row map(java.sql.ResultSet r) throws SQLException {
        return new Row(r.getLong(1), r.getLong(2), r.getLong(3), "ENROLLED".equals(r.getString(4)), r.getString(5));
    }
}
