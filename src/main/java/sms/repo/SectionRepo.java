package sms.repo;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import sms.domain.SectionCode;

public final class SectionRepo {
    public record Locked(long id, long courseId, long termId, int capacity, int seatsTaken) {
    }

    /** One line of the section list; the enrolment fields are the viewing student's own. */
    public record Listed(long id, long courseId, String courseCode, int sectionNo, String title, String termCode, boolean open,
            int capacity, int seatsTaken, Long enrolmentId, boolean enrolled, String grade, long instructorId,
            String instructor) {
        public String code() {
            return SectionCode.of(courseCode, sectionNo);
        }

        /** The code and term, as labels and page titles name a section. */
        public String label() {
            return code() + ", " + termCode;
        }

        public int seatsLeft() {
            return capacity - seatsTaken;
        }
    }

    public record Summary(long id, String courseCode, int sectionNo, String title, String termCode, boolean open,
            long instructorId, String instructor) {
        public String code() {
            return SectionCode.of(courseCode, sectionNo);
        }
    }

    private SectionRepo() {
    }

    public static Optional<Locked> lock(Connection c, long id) throws SQLException {
        return Sql.one(c, r -> new Locked(r.getLong(1), r.getLong(2), r.getLong(3), r.getInt(4), r.getInt(5)),
                "SELECT id, course_id, term_id, capacity, seats_taken FROM section WHERE id = ? FOR UPDATE", id);
    }

    public static void addSeats(Connection c, long id, int delta) throws SQLException {
        Sql.update(c, "UPDATE section SET seats_taken = seats_taken + ? WHERE id = ?", delta, id);
    }

    public static void setCapacity(Connection c, long id, int capacity) throws SQLException {
        Sql.update(c, "UPDATE section SET capacity = ? WHERE id = ?", capacity, id);
    }

    public static Optional<Summary> summary(Connection c, long id) throws SQLException {
        return Sql.one(c, r -> new Summary(r.getLong(1), r.getString(2), r.getInt(3), r.getString(4), r.getString(5),
                        r.getBoolean(6), r.getLong(7), r.getString(8)),
                "SELECT s.id, c.code, s.section_no, c.title, t.code, t.enrolment_open, s.instructor_id, u.username"
                        + " FROM section s JOIN course c ON c.id = s.course_id JOIN term t ON t.id = s.term_id"
                        + " JOIN app_user u ON u.id = s.instructor_id WHERE s.id = ?",
                id);
    }

    public static List<Listed> list(Connection c, Long studentId) throws SQLException {
        return Sql.list(c, r -> new Listed(r.getLong(1), r.getLong(2), r.getString(3), r.getInt(4), r.getString(5),
                        r.getString(6), r.getBoolean(7), r.getInt(8), r.getInt(9), r.getObject(10, Long.class),
                        "ENROLLED".equals(r.getString(11)), r.getString(12), r.getLong(13), r.getString(14)),
                "SELECT s.id, c.id, c.code, s.section_no, c.title, t.code, t.enrolment_open, s.capacity,"
                        + " s.seats_taken, e.id, e.status, e.grade, s.instructor_id, u.username FROM section s"
                        + " JOIN course c ON c.id = s.course_id JOIN term t ON t.id = s.term_id"
                        + " JOIN app_user u ON u.id = s.instructor_id"
                        + " LEFT JOIN enrolment e ON e.section_id = s.id AND e.student_id = ?"
                        + " ORDER BY t.starts_on DESC, c.code, s.section_no",
                studentId);
    }
}
