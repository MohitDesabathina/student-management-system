package sms.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import sms.db.Tx;
import sms.domain.Actor;
import sms.domain.Gpa;
import sms.domain.Grade;
import sms.domain.Refusal;
import sms.domain.Role;
import sms.domain.SectionCode;
import sms.repo.EnrolmentRepo;
import sms.repo.StudentRepo;

/** A student's courses by term, for that student and the administrator. */
public final class TranscriptService {
    /** {@code grade} is null while the course is in progress. */
    public record Line(String courseCode, String sectionCode, String title, int credits, String grade) {
    }

    public record Term(String code, List<Line> lines, String gpa) {
    }

    public record Transcript(String studentNumber, String fullName, List<Term> terms, String cumulativeGpa) {
    }

    private final Tx tx;

    public TranscriptService(Tx tx) {
        this.tx = tx;
    }

    public Transcript transcript(Actor actor, long studentId) {
        boolean self = actor.role() == Role.STUDENT && Long.valueOf(studentId).equals(actor.studentId());
        if (!self && actor.role() != Role.ADMIN) {
            Audited.refused(tx, actor.userId(), "TRANSCRIPT", "student", studentId, Refusal.Code.FORBIDDEN,
                    c -> AuditDetail.student(c, studentId));
            throw new Refusal(Refusal.Code.FORBIDDEN, "You may only read your own transcript.");
        }
        return tx.run(c -> {
            StudentRepo.Listed student = StudentRepo.find(c, studentId)
                    .orElseThrow(() -> new Refusal(Refusal.Code.NOT_FOUND, "No such student."));
            // One statement, so the rows are one consistent view.
            return build(student, EnrolmentRepo.courses(c, studentId));
        });
    }

    private static Transcript build(StudentRepo.Listed student, List<EnrolmentRepo.Course> courses) {
        Map<String, List<EnrolmentRepo.Course>> byTerm = new LinkedHashMap<>();
        for (EnrolmentRepo.Course course : courses) {
            byTerm.computeIfAbsent(course.termCode(), code -> new ArrayList<>()).add(course);
        }
        List<Term> terms = byTerm.entrySet().stream()
                .map(e -> new Term(e.getKey(), e.getValue().stream()
                        .map(c -> new Line(c.code(), SectionCode.of(c.code(), c.sectionNo()), c.title(), c.credits(),
                                c.grade()))
                        .toList(), gpa(e.getValue())))
                .toList();
        return new Transcript(student.number(), student.fullName(), terms, gpa(courses));
    }

    private static String gpa(List<EnrolmentRepo.Course> courses) {
        return Gpa.of(courses.stream()
                .filter(c -> c.grade() != null)
                .map(c -> new Gpa.Graded(c.credits(), Grade.of(c.grade())))
                .toList());
    }
}
