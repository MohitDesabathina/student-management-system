package sms.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static sms.TestDb.as;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import sms.TestDb;
import sms.domain.Actor;
import sms.domain.Refusal;
import sms.domain.Role;

class GradeServiceTest {
    private TestDb t;
    private GradeService grades;
    private Actor instructor;
    private long student;
    private long section;
    private long enrolment;

    protected TestDb.Engine engine() {
        return TestDb.Engine.H2;
    }

    @BeforeEach
    void setUp() {
        t = TestDb.create(engine());
        grades = new GradeService(t.db.tx());
        student = t.student();
        section = t.openSection(5);
        instructor = new Actor(t.number("SELECT instructor_id FROM section WHERE id = ?", section),
                Role.INSTRUCTOR, null);
        new EnrolmentService(t.db.tx()).enrol(as(student), student, section);
        enrolment = t.number("SELECT id FROM enrolment WHERE student_id = ?", student);
    }

    @AfterEach
    void tearDown() {
        t.close();
    }

    private Refusal.Code refused(Actor actor, long id, String grade, String expected) {
        return assertThrows(Refusal.class, () -> grades.setGrade(actor, id, grade, expected)).code();
    }

    private long withGrade(String grade) {
        return t.number("SELECT COUNT(*) FROM enrolment WHERE id = ? AND grade = ?", enrolment, grade);
    }

    private long audit(String outcome) {
        return t.number("SELECT COUNT(*) FROM audit_log WHERE action = 'GRADE' AND outcome = ?", outcome);
    }

    @Test
    void theInstructorEntersAndCorrectsAGradeAndEachChangeIsAudited() {
        assertEquals(section, grades.setGrade(instructor, enrolment, "B+", "").section().id());
        assertEquals(1, withGrade("B+"));

        grades.setGrade(instructor, enrolment, "A-", "B+");
        grades.setGrade(instructor, enrolment, "A-", "A-");

        assertEquals(1, withGrade("A-"));
        assertEquals(2, audit("OK"), "an unchanged grade writes nothing");
    }

    @Test
    void onlyTheSectionsInstructorSetsAGrade() {
        Actor admin = new Actor(1000, Role.ADMIN, null);
        Actor colleague = new Actor(t.user("other", "x", Role.INSTRUCTOR, null), Role.INSTRUCTOR, null);

        assertEquals(Refusal.Code.FORBIDDEN, refused(admin, enrolment, "A", ""));
        assertEquals(Refusal.Code.FORBIDDEN, refused(colleague, enrolment, "A", ""));
        assertEquals(Refusal.Code.FORBIDDEN, refused(as(student), enrolment, "A", ""));
        assertEquals(Refusal.Code.FORBIDDEN, refused(colleague, enrolment + 999, "A", ""), "ids are not revealed");
        assertEquals(0, withGrade("A"));
        assertEquals(4, audit("REFUSED"));
    }

    @Test
    void aStaleFormIsRejectedAndOverwritesNothing() {
        grades.setGrade(instructor, enrolment, "B", "");

        assertEquals(Refusal.Code.STALE, refused(instructor, enrolment, "C", ""));
        assertEquals(Refusal.Code.STALE, refused(instructor, enrolment, "C", "A"));

        assertEquals(1, withGrade("B"));
    }

    @Test
    void anUnknownGradeOrADroppedEnrolmentIsInvalid() {
        assertEquals(Refusal.Code.INVALID, refused(instructor, enrolment, "E", ""));
        assertEquals(Refusal.Code.INVALID, refused(instructor, enrolment, "", ""));

        t.update("UPDATE enrolment SET status = 'DROPPED' WHERE id = ?", enrolment);

        assertEquals(Refusal.Code.INVALID, refused(instructor, enrolment, "A", ""));
        assertEquals(0, withGrade("A"));
    }
}
