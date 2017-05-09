package sms.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static sms.TestDb.as;

import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import sms.TestDb;
import sms.domain.Actor;
import sms.domain.Refusal;
import sms.domain.Role;

/** The enrolment rules, run on H2 and, when available, on MySQL. */
public abstract class EnrolmentRules {
    private final Actor admin = new Actor(1000, Role.ADMIN, null);
    private TestDb t;
    private EnrolmentService service;

    protected abstract TestDb.Engine engine();

    @BeforeEach
    void setUp() {
        t = TestDb.create(engine());
        service = new EnrolmentService(t.db.tx());
    }

    @AfterEach
    void tearDown() {
        t.close();
    }

    private Refusal.Code refused(Runnable action) {
        return assertThrows(Refusal.class, action::run).code();
    }

    private long enrolmentId(long student, long section) {
        return t.number("SELECT id FROM enrolment WHERE student_id = ? AND section_id = ?", student, section);
    }

    private void grade(long student, long section, String grade) {
        t.update("UPDATE enrolment SET grade = ? WHERE student_id = ? AND section_id = ?", grade, student, section);
    }

    @Test
    void enrolTakesOneSeatAndASecondRequestChangesNothing() {
        long student = t.student();
        long section = t.openSection(2);

        service.enrol(as(student), student, section);
        service.enrol(as(student), student, section);

        assertEquals(1, t.seatsTaken(section));
        assertEquals(1, t.activeRows(section));
    }

    @Test
    void fullSectionIsRefused() {
        long first = t.student();
        long second = t.student();
        long section = t.openSection(1);
        service.enrol(as(first), first, section);

        assertEquals(Refusal.Code.FULL, refused(() -> service.enrol(as(second), second, section)));
        assertEquals(1, t.seatsTaken(section));
        assertEquals(1, t.activeRows(section));
    }

    @Test
    void studentCannotEnrolSomeoneElseButAnAdminCan() {
        long me = t.student();
        long other = t.student();
        long section = t.openSection(2);

        assertEquals(Refusal.Code.FORBIDDEN, refused(() -> service.enrol(as(me), other, section)));
        assertEquals(0, t.activeRows(section));
        service.enrol(admin, other, section);
        assertEquals(1, t.activeRows(section));
    }

    @Test
    void twoSectionsOfOneCourseAreToldApartByCodeAndInstructor() {
        long student = t.student();
        long course = t.course("TWIN");
        long term = t.term(true);
        t.section(course, term, 5);
        long second = t.section(course, term, 1);
        service.enrol(as(student), student, second);

        assertEquals(List.of("TWIN-01 teacher", "TWIN-02 teacher"), new CatalogueService(t.db.tx())
                .sections(as(student)).stream().map(s -> s.code() + " " + s.instructor()).toList());
        assertEquals("TWIN-02", new RosterService(t.db.tx()).roster(admin, second).section().code());
        assertEquals("TWIN-02", new TranscriptService(t.db.tx()).transcript(as(student), student)
                .terms().getFirst().lines().getFirst().sectionCode());
        long late = t.student();
        assertEquals("TWIN-02 is full.",
                assertThrows(Refusal.class, () -> service.enrol(as(late), late, second)).getMessage());
    }

    /** MySQL's collation and Java's case folding both count some other characters as these letters. */
    @Test
    void aStudentNumberIgnoresLetterCaseAndNothingElse() {
        for (String number : List.of("s1", "kim1")) {
            t.insert("INSERT INTO student (student_number, full_name, email) VALUES (?, 'Someone', ?)",
                    number, number + "@example.test");
        }
        long section = t.openSection(5);
        CatalogueService catalogue = new CatalogueService(t.db.tx());

        assertEquals("s1", catalogue.student(admin, "S1").number());
        assertEquals("kim1", catalogue.student(admin, "KIM1").number());
        // Long s, capital I with a dot, a full-width one, an accent and a zero-width space.
        for (String other : List.of("\u017F1", "K\u0130M1", "s\uFF11", "k\u00EDm1", "s\u200B1")) {
            assertEquals(Refusal.Code.NOT_FOUND, refused(() -> catalogue.student(admin, other)), other);
            assertEquals(Refusal.Code.NOT_FOUND, refused(() -> service.enrolByNumber(admin, other, section)), other);
        }
        assertEquals(0, t.activeRows(section));
    }

    @Test
    void closedTermIsRefused() {
        long student = t.student();
        long section = t.section(t.course("OLD"), t.term(false), 5);

        assertEquals(Refusal.Code.CLOSED, refused(() -> service.enrol(as(student), student, section)));
        assertEquals(0, t.seatsTaken(section));
    }

    @Test
    void oneActiveSectionPerCourseAndTermUntilItIsDropped() {
        long student = t.student();
        long course = t.course("TWO");
        long term = t.term(true);
        long first = t.section(course, term, 5);
        long second = t.section(course, term, 5);
        service.enrol(as(student), student, first);

        assertEquals(Refusal.Code.DUPLICATE_COURSE, refused(() -> service.enrol(as(student), student, second)));

        service.drop(as(student), enrolmentId(student, first));
        service.enrol(as(student), student, second);
        assertEquals(0, t.seatsTaken(first));
        assertEquals(1, t.seatsTaken(second));
    }

    @Test
    void theSameCourseMayBeTakenAgainInALaterTerm() {
        long student = t.student();
        long course = t.course("AGAIN");
        long old = t.section(course, t.term(true), 5);
        service.enrol(as(student), student, old);
        long later = t.section(course, t.term(true), 5);

        service.enrol(as(student), student, later);

        assertEquals(1, t.seatsTaken(later));
    }

    @Test
    void prerequisitesMustBeGradedHighEnoughAndAreNamedWhenMissing() {
        long student = t.student();
        long basics = t.course("BASICS");
        long maths = t.course("MATHS");
        long advanced = t.course("ADV");
        t.update("INSERT INTO prerequisite (course_id, required_course_id, min_points) VALUES (?, ?, 2.0)",
                advanced, basics);
        t.update("INSERT INTO prerequisite (course_id, required_course_id, min_points) VALUES (?, ?, 2.0)",
                advanced, maths);
        long term = t.term(true);
        long basicsSection = t.section(basics, term, 5);
        long mathsSection = t.section(maths, term, 5);
        long target = t.section(advanced, term, 5);
        service.enrol(as(student), student, basicsSection);
        service.enrol(as(student), student, mathsSection);

        Refusal inProgress = assertThrows(Refusal.class, () -> service.enrol(as(student), student, target));
        assertEquals(Refusal.Code.PREREQUISITE, inProgress.code());
        assertEquals(List.of("BASICS", "MATHS"), inProgress.missing());

        grade(student, basicsSection, "A");
        grade(student, mathsSection, "C-");
        Refusal tooLow = assertThrows(Refusal.class, () -> service.enrol(as(student), student, target));
        assertEquals(List.of("MATHS"), tooLow.missing());
        assertEquals(0, t.seatsTaken(target));

        grade(student, mathsSection, "C");
        service.enrol(as(student), student, target);
        assertEquals(1, t.seatsTaken(target));
    }

    @Test
    void dropFreesTheSeatOnceAndReEnrollingReusesTheRow() {
        long student = t.student();
        long section = t.openSection(1);
        service.enrol(as(student), student, section);
        long id = enrolmentId(student, section);

        service.drop(as(student), id);
        service.drop(as(student), id);

        assertEquals(0, t.seatsTaken(section));
        assertEquals(0, t.activeRows(section));
        service.enrol(as(student), student, section);
        assertEquals(id, enrolmentId(student, section));
        assertEquals(1, t.seatsTaken(section));
    }

    @Test
    void onlyTheOwnerOrAnAdminMayDrop() {
        long owner = t.student();
        long other = t.student();
        long section = t.openSection(2);
        service.enrol(as(owner), owner, section);
        long id = enrolmentId(owner, section);

        assertEquals(Refusal.Code.FORBIDDEN, refused(() -> service.drop(as(other), id)));
        assertEquals(Refusal.Code.FORBIDDEN, refused(() -> service.drop(as(other), id + 999)),
                "a student cannot tell which ids exist");
        assertEquals(Refusal.Code.NOT_FOUND, refused(() -> service.drop(admin, id + 999)));
        assertEquals(1, t.seatsTaken(section));
        service.drop(admin, id);
        assertEquals(0, t.seatsTaken(section));
    }

    @Test
    void gradedOrClosedEnrolmentsCannotBeDropped() {
        long student = t.student();
        long graded = t.openSection(2);
        service.enrol(as(student), student, graded);
        grade(student, graded, "B");
        long term = t.term(true);
        long closing = t.section(t.course("LATE"), term, 2);
        service.enrol(as(student), student, closing);
        t.update("UPDATE term SET enrolment_open = FALSE WHERE id = ?", term);

        assertEquals(Refusal.Code.GRADED, refused(() -> service.drop(as(student), enrolmentId(student, graded))));
        assertEquals(Refusal.Code.CLOSED, refused(() -> service.drop(as(student), enrolmentId(student, closing))));
        assertEquals(1, t.seatsTaken(graded));
        assertEquals(1, t.seatsTaken(closing));
    }

    @Test
    void onlyAnAdminChangesCapacityAndNeverBelowTheSeatsTaken() {
        long first = t.student();
        long second = t.student();
        long section = t.openSection(3);
        service.enrol(as(first), first, section);
        service.enrol(as(second), second, section);

        assertEquals(Refusal.Code.FORBIDDEN, refused(() -> service.setCapacity(as(first), section, 9)));
        assertEquals(Refusal.Code.BELOW_SEATS, refused(() -> service.setCapacity(admin, section, 1)));
        assertEquals(Refusal.Code.INVALID, refused(() -> service.setCapacity(admin, section, -1)));
        assertEquals(Refusal.Code.INVALID, refused(() -> service.setCapacity(admin, section, 1001)));
        assertEquals(3, t.number("SELECT capacity FROM section WHERE id = ?", section));
        service.setCapacity(admin, section, 2);
        assertEquals(2, t.number("SELECT capacity FROM section WHERE id = ?", section));
    }

    /** MySQL's collation also ignores accents and invisible characters, which must not pick a student. */
    @Test
    void onlyAnAdminEnrolsByNumberAndTheNumberIgnoresLetterCaseAndNothingElse() {
        long student = t.student();
        long section = t.openSection(2);

        for (String other : List.of("\u015B1", "s1\u200B", "s\u00001")) {
            assertEquals(Refusal.Code.NOT_FOUND, refused(() -> service.enrolByNumber(admin, other, section)), other);
        }
        assertEquals(Refusal.Code.FORBIDDEN, refused(() -> service.enrolByNumber(as(student), "s1", section)));
        assertEquals(0, t.activeRows(section));

        assertEquals(student, service.enrolByNumber(admin, "S1", section).student().id());
        assertEquals(1, t.activeRows(section));
    }
}
