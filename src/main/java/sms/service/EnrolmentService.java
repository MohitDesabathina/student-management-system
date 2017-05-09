package sms.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import sms.db.Tx;
import sms.domain.Actor;
import sms.domain.Prerequisites;
import sms.domain.Refusal;
import sms.domain.Role;
import sms.repo.AuditRepo;
import sms.repo.CourseRepo;
import sms.repo.EnrolmentRepo;
import sms.repo.SectionRepo;
import sms.repo.StudentRepo;

/**
 * Everything that moves seats. Every write takes its locks in one order: student, section, enrolment,
 * then the audit insert. A successful change and its audit row share one transaction.
 */
public final class EnrolmentService {
    private static final int MAX_CAPACITY = 1000;

    private final Tx tx;

    public EnrolmentService(Tx tx) {
        this.tx = tx;
    }

    /** Who and where an enrolment or drop concerned; {@code changed} is false for a repeated request. */
    public record Enrolment(StudentRepo.Listed student, SectionRepo.Summary section, boolean changed) {
    }

    public record Capacity(SectionRepo.Summary section, int previous, int current) {
    }

    public Enrolment enrol(Actor actor, long studentId, long sectionId) {
        return Audited.run(tx, actor, "ENROL", "section", sectionId,
                c -> AuditDetail.student(c, studentId) + " " + AuditDetail.section(c, sectionId), c -> {
                    requireSelfOrAdmin(actor, studentId);
                    return enrol(c, actor, studentId, sectionId);
                });
    }

    /** The administrator's form: the student is named by number, looked up in the same transaction. */
    public Enrolment enrolByNumber(Actor actor, String studentNumber, long sectionId) {
        return Audited.run(tx, actor, "ENROL", "section", sectionId,
                c -> AuditDetail.typedStudent(c, studentNumber) + " " + AuditDetail.section(c, sectionId), c -> {
                    if (actor.role() != Role.ADMIN) {
                        throw new Refusal(Refusal.Code.FORBIDDEN, "Only an administrator enrols by student number.");
                    }
                    return enrol(c, actor, StudentNumbers.require(c, studentNumber).id(), sectionId);
                });
    }

    public Enrolment drop(Actor actor, long enrolmentId) {
        return Audited.run(tx, actor, "DROP", "enrolment", enrolmentId,
                c -> AuditDetail.enrolment(c, enrolmentId), c -> drop(c, actor, enrolmentId));
    }

    public Capacity setCapacity(Actor actor, long sectionId, int capacity) {
        return Audited.run(tx, actor, "CAPACITY", "section", sectionId,
                c -> AuditDetail.section(c, sectionId) + " requested=" + capacity, c -> {
                    if (actor.role() != Role.ADMIN) {
                        throw new Refusal(Refusal.Code.FORBIDDEN, "Only an administrator changes capacity.");
                    }
                    return setCapacity(c, actor, sectionId, capacity);
                });
    }

    private Enrolment enrol(Connection c, Actor actor, long studentId, long sectionId) throws SQLException {
        StudentRepo.Listed student = StudentRepo.lock(c, studentId)
                .orElseThrow(() -> new Refusal(Refusal.Code.NOT_FOUND, "No such student."));
        SectionRepo.Locked section = lockSection(c, sectionId);
        Optional<EnrolmentRepo.Row> existing = EnrolmentRepo.lock(c, studentId, sectionId);
        SectionRepo.Summary summary = SectionRepo.summary(c, sectionId).orElseThrow();
        if (existing.isPresent() && existing.get().enrolled()) {
            return new Enrolment(student, summary, false);
        }
        requireOpen(summary);
        if (EnrolmentRepo.hasActiveInCourse(c, studentId, section.courseId(), section.termId())) {
            throw new Refusal(Refusal.Code.DUPLICATE_COURSE, "Already enrolled in another section of this course"
                    + " this term, so not in " + summary.code() + ".");
        }
        List<String> missing = Prerequisites.missing(
                CourseRepo.requirements(c, section.courseId()), CourseRepo.gradedAttempts(c, studentId));
        if (!missing.isEmpty()) {
            throw new Refusal(Refusal.Code.PREREQUISITE,
                    "Missing prerequisites for " + summary.code() + ": " + String.join(", ", missing) + ".", missing);
        }
        if (section.seatsTaken() >= section.capacity()) {
            throw new Refusal(Refusal.Code.FULL, summary.code() + " is full.");
        }
        SectionRepo.addSeats(c, sectionId, 1);
        EnrolmentRepo.enrol(c, studentId, sectionId, existing);
        AuditRepo.insert(c, actor.userId(), "ENROL", "section", sectionId, "OK", AuditDetail.of(student, summary));
        return new Enrolment(student, summary, true);
    }

    private Enrolment drop(Connection c, Actor actor, long enrolmentId) throws SQLException {
        // Student and section never change on a row, so reading them before locking is safe.
        Optional<EnrolmentRepo.Row> found = EnrolmentRepo.find(c, enrolmentId);
        if (found.isEmpty()) {
            // A student learns nothing about which ids exist.
            requireSelfOrAdmin(actor, -1);
            throw new Refusal(Refusal.Code.NOT_FOUND, "No such enrolment.");
        }
        long studentId = found.get().studentId();
        long sectionId = found.get().sectionId();
        requireSelfOrAdmin(actor, studentId);
        StudentRepo.Listed student = StudentRepo.lock(c, studentId).orElseThrow();
        lockSection(c, sectionId);
        EnrolmentRepo.Row row = EnrolmentRepo.lock(c, studentId, sectionId).orElseThrow();
        SectionRepo.Summary summary = SectionRepo.summary(c, sectionId).orElseThrow();
        if (!row.enrolled()) {
            return new Enrolment(student, summary, false);
        }
        if (row.grade() != null) {
            throw new Refusal(Refusal.Code.GRADED,
                    "The enrolment in " + summary.code() + " is graded and cannot be dropped.");
        }
        requireOpen(summary);
        SectionRepo.addSeats(c, sectionId, -1);
        EnrolmentRepo.drop(c, enrolmentId);
        AuditRepo.insert(c, actor.userId(), "DROP", "enrolment", enrolmentId, "OK", AuditDetail.of(student, summary));
        return new Enrolment(student, summary, true);
    }

    private Capacity setCapacity(Connection c, Actor actor, long sectionId, int capacity) throws SQLException {
        if (capacity < 0 || capacity > MAX_CAPACITY) {
            throw new Refusal(Refusal.Code.INVALID, "Capacity must be from 0 to " + MAX_CAPACITY + ".");
        }
        SectionRepo.Locked section = lockSection(c, sectionId);
        SectionRepo.Summary summary = SectionRepo.summary(c, sectionId).orElseThrow();
        if (capacity < section.seatsTaken()) {
            throw new Refusal(Refusal.Code.BELOW_SEATS, summary.code() + " has " + section.seatsTaken()
                    + " seats taken; capacity cannot go below that.");
        }
        Capacity result = new Capacity(summary, section.capacity(), capacity);
        if (capacity == section.capacity()) {
            return result;
        }
        SectionRepo.setCapacity(c, sectionId, capacity);
        AuditRepo.insert(c, actor.userId(), "CAPACITY", "section", sectionId, "OK",
                AuditDetail.section(summary) + " capacity=" + section.capacity() + "->" + capacity);
        return result;
    }

    private static SectionRepo.Locked lockSection(Connection c, long sectionId) throws SQLException {
        return SectionRepo.lock(c, sectionId)
                .orElseThrow(() -> new Refusal(Refusal.Code.NOT_FOUND, "No such section."));
    }

    private static void requireOpen(SectionRepo.Summary section) {
        if (!section.open()) {
            throw new Refusal(Refusal.Code.CLOSED, "Enrolment is closed for " + section.code() + ".");
        }
    }

    private static void requireSelfOrAdmin(Actor actor, long studentId) {
        boolean self = actor.role() == Role.STUDENT && Long.valueOf(studentId).equals(actor.studentId());
        if (!self && actor.role() != Role.ADMIN) {
            throw new Refusal(Refusal.Code.FORBIDDEN, "You may only change your own enrolments.");
        }
    }
}
