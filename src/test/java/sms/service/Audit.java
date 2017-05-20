package sms.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static sms.TestDb.as;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import sms.TestDb;
import sms.db.DatabaseException;
import sms.domain.Actor;
import sms.domain.Refusal;
import sms.domain.Role;

public abstract class Audit {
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

    private long rows(String action, String outcome) {
        return t.number("SELECT COUNT(*) FROM audit_log WHERE action = ? AND outcome = ?", action, outcome);
    }

    private long rows() {
        return t.number("SELECT COUNT(*) FROM audit_log");
    }

    @Test
    void eachChangeWritesOneRowAndARepeatWritesNone() {
        long student = t.student();
        long section = t.openSection(2);

        service.enrol(as(student), student, section);
        service.enrol(as(student), student, section);
        long id = t.number("SELECT id FROM enrolment");
        service.drop(as(student), id);
        service.drop(as(student), id);
        service.setCapacity(admin, section, 5);
        service.setCapacity(admin, section, 5);

        assertEquals(1, rows("ENROL", "OK"));
        assertEquals(1, rows("DROP", "OK"));
        assertEquals(1, rows("CAPACITY", "OK"));
        assertEquals(3, rows());
        assertEquals(student, t.number("SELECT actor_id FROM audit_log WHERE action = 'ENROL'"));
    }

    @Test
    void refusalsAreLogged() {
        long student = t.student();
        long section = t.openSection(0);

        assertThrows(Refusal.class, () -> service.enrol(as(student), student, section));
        assertThrows(Refusal.class, () -> service.setCapacity(as(student), section, 4));

        assertEquals(1, rows("ENROL", "REFUSED"));
        assertEquals(1, rows("CAPACITY", "REFUSED"));
        assertEquals(1, t.number("SELECT COUNT(*) FROM audit_log WHERE detail LIKE '%FULL%'"));
    }

    @Test
    void acceptedAndRefusedEntriesNameTheStudentNumberSectionCodeAndTermAlike() {
        long one = t.student();
        long two = t.student();
        long section = t.section(t.course("AUD"), t.term(true), 1);
        Actor teacher = new Actor(t.number("SELECT instructor_id FROM section"), Role.INSTRUCTOR, null);
        GradeService grades = new GradeService(t.db.tx());

        service.enrol(as(one), one, section);
        service.drop(as(one), t.number("SELECT id FROM enrolment"));
        service.enrol(admin, one, section);
        long id = t.number("SELECT id FROM enrolment");
        refuse(() -> service.enrol(as(two), two, section));
        refuse(() -> service.enrolByNumber(admin, "S2", section));
        refuse(() -> service.enrolByNumber(admin, "zz9", section));
        refuse(() -> service.enrolByNumber(admin, "z".repeat(5000), section));
        service.setCapacity(admin, section, 3);
        refuse(() -> service.setCapacity(admin, section, 0));
        grades.setGrade(teacher, id, "B", "");
        refuse(() -> grades.setGrade(teacher, id, "C", ""));
        refuse(() -> service.drop(as(one), id));
        refuse(() -> service.drop(admin, id + 999));
        refuse(() -> new RosterService(t.db.tx()).roster(as(one), section));
        refuse(() -> new TranscriptService(t.db.tx()).transcript(as(two), one));

        assertEquals(List.of(
                "student=s1 section=AUD-01 term=T3",
                "student=s1 section=AUD-01 term=T3",
                "student=s1 section=AUD-01 term=T3",
                "FULL student=s2 section=AUD-01 term=T3",
                "FULL student=s2 section=AUD-01 term=T3",
                "NOT_FOUND student=zz9 section=AUD-01 term=T3",
                "INVALID student=" + "z".repeat(20) + " section=AUD-01 term=T3",
                "section=AUD-01 term=T3 capacity=1->3",
                "BELOW_SEATS section=AUD-01 term=T3 requested=0",
                "student=s1 section=AUD-01 term=T3 grade=none->B",
                "STALE student=s1 section=AUD-01 term=T3 requested=C",
                "GRADED student=s1 section=AUD-01 term=T3",
                "NOT_FOUND enrolment=unknown",
                "FORBIDDEN section=AUD-01 term=T3",
                "FORBIDDEN student=s1"),
                t.strings("SELECT detail FROM audit_log ORDER BY id"));
    }

    @Test
    void sameSectionCodeInDifferentTermsKeepsTermContextAndNumericIds() {
        long student = t.student();
        long course = t.course("AUD");
        long open = t.section(course, t.term(true), 1);
        long full = t.section(course, t.term(true), 0);

        service.enrol(as(student), student, open);
        refuse(() -> service.enrol(as(student), student, full));

        assertEquals(List.of(
                "student=s1 section=AUD-01 term=T2",
                "FULL student=s1 section=AUD-01 term=T3"),
                t.strings("SELECT detail FROM audit_log ORDER BY id"));
        assertEquals(open, t.number("SELECT entity_id FROM audit_log WHERE outcome = 'OK'"));
        assertEquals(full, t.number("SELECT entity_id FROM audit_log WHERE outcome = 'REFUSED'"));
    }

    private static void refuse(Runnable request) {
        assertThrows(Refusal.class, request::run);
    }

    @Test
    void anOverlongNumberOutsideTheBasicPlaneIsCutAndStillLogged() {
        long section = t.openSection(1);

        refuse(() -> service.enrolByNumber(admin, "a" + "\uD83D\uDE00".repeat(400), section));

        assertEquals(1, rows("ENROL", "REFUSED"));
    }

    @Test
    void whenTheAuditInsertFailsTheChangeIsRolledBack() {
        long student = t.student();
        long section = t.openSection(2);
        t.update("DROP TABLE audit_log");

        assertThrows(DatabaseException.class, () -> service.enrol(as(student), student, section));

        assertEquals(0, t.seatsTaken(section));
        assertEquals(0, t.activeRows(section));
    }

    @Test
    void theLogAndARosterReadBackFromTheEngine() {
        long student = t.student();
        long section = t.openSection(2);
        service.enrol(as(student), student, section);
        service.setCapacity(admin, section, 3);

        AuditService.Page log = new AuditService(t.db.tx()).page(admin, 1);
        RosterService.Roster roster = new RosterService(t.db.tx()).roster(admin, section);

        assertEquals(List.of("CAPACITY", "ENROL"), log.entries().stream().map(e -> e.action()).toList());
        assertEquals(1, roster.members().size());
        assertEquals("s1", roster.members().getFirst().studentNumber());
    }

    @Test
    void dropCapacityAndGradeAreRolledBackWhenTheirAuditInsertFails() {
        long student = t.student();
        long section = t.openSection(2);
        service.enrol(as(student), student, section);
        long id = t.number("SELECT id FROM enrolment");
        Actor teacher = new Actor(t.number("SELECT instructor_id FROM section"), Role.INSTRUCTOR, null);
        t.update("DROP TABLE audit_log");

        assertThrows(DatabaseException.class, () -> service.drop(as(student), id));
        assertThrows(DatabaseException.class, () -> service.setCapacity(admin, section, 9));
        assertThrows(DatabaseException.class, () -> new GradeService(t.db.tx()).setGrade(teacher, id, "A", ""));

        assertEquals(1, t.activeRows(section));
        assertEquals(1, t.seatsTaken(section));
        assertEquals(2, t.number("SELECT capacity FROM section"));
        assertEquals(0, t.number("SELECT COUNT(*) FROM enrolment WHERE grade IS NOT NULL"));
    }

}
