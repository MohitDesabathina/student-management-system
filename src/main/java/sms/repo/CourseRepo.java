package sms.repo;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import sms.domain.Grade;
import sms.domain.Prerequisites;

public final class CourseRepo {
    private CourseRepo() {
    }

    public static List<Prerequisites.Requirement> requirements(Connection c, long courseId) throws SQLException {
        return Sql.list(c, r -> new Prerequisites.Requirement(r.getLong(1), r.getString(2), r.getBigDecimal(3)),
                "SELECT p.required_course_id, c.code, p.min_points FROM prerequisite p"
                        + " JOIN course c ON c.id = p.required_course_id WHERE p.course_id = ? ORDER BY c.code",
                courseId);
    }

    /** Every course's requirements, by the id of the course that has them. */
    public static Map<Long, List<Prerequisites.Requirement>> allRequirements(Connection c) throws SQLException {
        record Row(long courseId, Prerequisites.Requirement requirement) {
        }
        return Sql.list(c, r -> new Row(r.getLong(1),
                        new Prerequisites.Requirement(r.getLong(2), r.getString(3), r.getBigDecimal(4))),
                "SELECT p.course_id, p.required_course_id, c.code, p.min_points FROM prerequisite p"
                        + " JOIN course c ON c.id = p.required_course_id ORDER BY c.code")
                .stream()
                .collect(Collectors.groupingBy(Row::courseId, Collectors.mapping(Row::requirement,
                        Collectors.toList())));
    }

    public static List<Prerequisites.Attempt> gradedAttempts(Connection c, long studentId) throws SQLException {
        return Sql.list(c, r -> new Prerequisites.Attempt(r.getLong(1), Grade.of(r.getString(2))),
                "SELECT s.course_id, e.grade FROM enrolment e JOIN section s ON s.id = e.section_id"
                        + " WHERE e.student_id = ? AND e.grade IS NOT NULL",
                studentId);
    }
}
