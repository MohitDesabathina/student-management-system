package sms.service;

import java.sql.Connection;
import java.sql.SQLException;
import sms.repo.EnrolmentRepo;
import sms.repo.SectionRepo;
import sms.repo.StudentRepo;

/**
 * How the audit log names who and what, the same for a change made and a change refused:
 * {@code student=<number> section=<code> term=<term>}. Database ids are in the entry's own columns.
 */
final class AuditDetail {
    private static final String UNKNOWN = "unknown";

    private AuditDetail() {
    }

    static String of(StudentRepo.Listed student, SectionRepo.Summary section) {
        return student(student.number()) + " " + section(section);
    }

    static String student(String number) {
        return "student=" + number;
    }

    static String section(SectionRepo.Summary section) {
        return "section=" + section.code() + " term=" + section.termCode();
    }

    /** For a request that was refused before both records were in hand. */
    static String student(Connection c, long studentId) throws SQLException {
        return student(StudentRepo.find(c, studentId).map(StudentRepo.Listed::number).orElse(UNKNOWN));
    }

    static String section(Connection c, long sectionId) throws SQLException {
        return SectionRepo.summary(c, sectionId).map(AuditDetail::section).orElse("section=" + UNKNOWN);
    }

    /**
     * A number as an administrator typed it: the stored spelling if it names a student, otherwise what was
     * typed, cut to the longest number there can be so that it cannot push the section out of the entry.
     */
    static String typedStudent(Connection c, String typed) throws SQLException {
        String number = typed.strip();
        var found = StudentRepo.findByNumber(c, number);
        if (found.isPresent()) {
            return student(found.get().number());
        }
        return student(number.isEmpty() ? UNKNOWN : number.codePoints().limit(StudentNumbers.MAX_LENGTH)
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString());
    }

    static String enrolment(Connection c, long enrolmentId) throws SQLException {
        var found = EnrolmentRepo.find(c, enrolmentId);
        return found.isEmpty() ? "enrolment=" + UNKNOWN
                : student(c, found.get().studentId()) + " " + section(c, found.get().sectionId());
    }
}
