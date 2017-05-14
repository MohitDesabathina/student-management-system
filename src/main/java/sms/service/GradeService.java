package sms.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Objects;
import sms.db.Tx;
import sms.domain.Actor;
import sms.domain.Grade;
import sms.domain.Refusal;
import sms.domain.Role;
import sms.repo.AuditRepo;
import sms.repo.EnrolmentRepo;
import sms.repo.SectionRepo;
import sms.repo.StudentRepo;

/** Grade entry and correction by the section's instructor. Locks: student, enrolment, then the audit insert. */
public final class GradeService {
    private final Tx tx;

    public GradeService(Tx tx) {
        this.tx = tx;
    }

    /** A saved grade; {@code previous} is null if there was none, and may equal {@code current}. */
    public record Graded(StudentRepo.Listed student, SectionRepo.Summary section, String previous, String current) {
    }

    /**
     * {@code expectedGrade} is the grade the form showed, empty for none; a different stored grade means
     * the form is stale.
     */
    public Graded setGrade(Actor actor, long enrolmentId, String grade, String expectedGrade) {
        // Only a listed grade is repeated in the log, not whatever the form carried.
        String requested = Grade.parse(grade).map(Grade::letter).orElse("invalid");
        return Audited.run(tx, actor, "GRADE", "enrolment", enrolmentId,
                c -> AuditDetail.enrolment(c, enrolmentId) + " requested=" + requested,
                c -> setGrade(c, actor, enrolmentId, grade, expectedGrade));
    }

    private Graded setGrade(Connection c, Actor actor, long enrolmentId, String grade, String expectedGrade)
            throws SQLException {
        // Student and section never change on a row, so reading them before locking is safe.
        EnrolmentRepo.Row found = EnrolmentRepo.find(c, enrolmentId).orElseThrow(GradeService::notYours);
        SectionRepo.Summary section = SectionRepo.summary(c, found.sectionId()).orElseThrow();
        if (actor.role() != Role.INSTRUCTOR || section.instructorId() != actor.userId()) {
            throw notYours();
        }
        StudentRepo.Listed student = StudentRepo.lock(c, found.studentId()).orElseThrow();
        EnrolmentRepo.Row row = EnrolmentRepo.lock(c, found.studentId(), found.sectionId()).orElseThrow();
        if (!row.enrolled()) {
            throw new Refusal(Refusal.Code.INVALID, "That student is no longer in " + section.code() + ".");
        }
        if (!Objects.requireNonNullElse(row.grade(), "").equals(expectedGrade)) {
            throw new Refusal(Refusal.Code.STALE,
                    "The grade in " + section.code()
                            + " changed after this page was loaded. Reload the roster and try again.");
        }
        Grade next = Grade.parse(grade)
                .orElseThrow(() -> new Refusal(Refusal.Code.INVALID, "That is not a grade."));
        Graded result = new Graded(student, section, row.grade(), next.letter());
        if (next.letter().equals(row.grade())) {
            return result;
        }
        EnrolmentRepo.setGrade(c, enrolmentId, next.letter());
        AuditRepo.insert(c, actor.userId(), "GRADE", "enrolment", enrolmentId, "OK",
                AuditDetail.of(student, section) + " grade=" + Objects.requireNonNullElse(row.grade(), "none") + "->"
                        + next.letter());
        return result;
    }

    /** The same answer for a missing row and someone else's, so ids are not revealed. */
    private static Refusal notYours() {
        return new Refusal(Refusal.Code.FORBIDDEN, "Only the section's instructor may set this grade.");
    }
}
