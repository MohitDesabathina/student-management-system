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

class TranscriptTest {
    private final Actor admin = new Actor(1000, Role.ADMIN, null);
    private TestDb t;
    private TranscriptService transcripts;

    protected TestDb.Engine engine() {
        return TestDb.Engine.H2;
    }

    @BeforeEach
    void setUp() {
        t = TestDb.create(engine());
        transcripts = new TranscriptService(t.db.tx());
    }

    @AfterEach
    void tearDown() {
        t.close();
    }

    private long term(String startsOn) {
        long term = t.term(true);
        t.update("UPDATE term SET starts_on = ? WHERE id = ?", startsOn, term);
        return term;
    }

    private void take(long student, String code, long term, String status, String grade) {
        long section = t.section(t.course(code), term, 5);
        t.update("INSERT INTO enrolment (student_id, section_id, status, grade) VALUES (?, ?, ?, ?)",
                student, section, status, grade);
    }

    @Test
    void listsGradedAndInProgressCoursesByTermWithTermAndCumulativeGpa() {
        long student = t.student();
        long later = term("2017-01-09");
        long earlier = term("2016-09-05");
        take(student, "LATER1", later, "ENROLLED", "C");
        take(student, "LATER2", later, "ENROLLED", null);
        take(student, "GONE", later, "DROPPED", null);
        take(student, "EARLY2", earlier, "ENROLLED", "B");
        take(student, "EARLY1", earlier, "ENROLLED", "A");

        TranscriptService.Transcript transcript = transcripts.transcript(as(student), student);

        assertEquals(List.of("EARLY1 A, EARLY2 B | 3.50", "LATER1 C, LATER2 null | 2.00"),
                transcript.terms().stream()
                        .map(term -> String.join(", ", term.lines().stream()
                                .map(line -> line.courseCode() + " " + line.grade()).toList()) + " | " + term.gpa())
                        .toList());
        // (12 + 9 + 6) / 9 credits
        assertEquals("3.00", transcript.cumulativeGpa());
        assertEquals("s1", transcript.studentNumber());
    }

    @Test
    void withNoGradesTheGpaIsNotAvailable() {
        long student = t.student();
        take(student, "NOW", term("2017-01-09"), "ENROLLED", null);

        TranscriptService.Transcript transcript = transcripts.transcript(admin, student);

        assertEquals("n/a", transcript.cumulativeGpa());
        assertEquals("n/a", transcript.terms().getFirst().gpa());
    }

    @Test
    void onlyTheOwnerOrAnAdminReadsItAndARefusalIsLogged() {
        long owner = t.student();
        long other = t.student();
        Actor instructor = new Actor(t.user("teach", "x", Role.INSTRUCTOR, null), Role.INSTRUCTOR, null);

        for (Actor actor : List.of(as(other), instructor)) {
            assertEquals(Refusal.Code.FORBIDDEN,
                    assertThrows(Refusal.class, () -> transcripts.transcript(actor, owner)).code());
        }
        assertEquals(Refusal.Code.NOT_FOUND,
                assertThrows(Refusal.class, () -> transcripts.transcript(admin, other + 999)).code());
        assertEquals(2, t.number("SELECT COUNT(*) FROM audit_log WHERE action = 'TRANSCRIPT'"
                + " AND outcome = 'REFUSED'"));
    }
}
