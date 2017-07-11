package sms.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static sms.TestDb.as;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import sms.FaultyDataSource;
import sms.TestDb;
import sms.db.BusyException;
import sms.db.Dialect;
import sms.db.Tx;
import sms.domain.Actor;
import sms.domain.Refusal;
import sms.domain.Role;
import sms.repo.SectionRepo;
import sms.repo.StudentRepo;

/** C1 to C8 from SPEC.md, run on H2 and, when available, on MySQL. */
public abstract class Concurrency {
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

    /** Runs all tasks at once and returns "OK" or the refusal code for each. Anything else fails the test. */
    private static List<String> together(List<Runnable> tasks, int threads) throws Exception {
        CyclicBarrier start = new CyclicBarrier(Math.min(threads, tasks.size()));
        AtomicInteger waiting = new AtomicInteger();
        List<Callable<String>> calls = new ArrayList<>();
        for (Runnable task : tasks) {
            calls.add(() -> {
                if (waiting.getAndIncrement() < start.getParties()) {
                    start.await(30, TimeUnit.SECONDS);
                }
                try {
                    task.run();
                    return "OK";
                } catch (Refusal refusal) {
                    return refusal.code().name();
                }
            });
        }
        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            List<String> results = new ArrayList<>();
            for (Future<String> future : pool.invokeAll(calls, 120, TimeUnit.SECONDS)) {
                results.add(future.get());
            }
            return results;
        }
    }

    private static Map<String, Long> tally(List<String> results) {
        return results.stream().collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
    }

    private List<Long> students(int count) {
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            ids.add(t.student());
        }
        return ids;
    }

    private List<Runnable> allEnrol(List<Long> students, long section) {
        return students.stream()
                .<Runnable>map(id -> () -> service.enrol(as(id), id, section))
                .toList();
    }

    private void reset(long... sections) {
        for (long section : sections) {
            t.update("DELETE FROM enrolment WHERE section_id = ?", section);
            t.update("UPDATE section SET seats_taken = 0 WHERE id = ?", section);
        }
    }

    private void assertCountersMatch(long section) {
        long active = t.activeRows(section);
        assertEquals(active, t.seatsTaken(section), "seats_taken must equal the active rows");
        assertTrue(active >= 0 && active <= t.number("SELECT capacity FROM section WHERE id = ?", section));
    }

    @Test
    void c1LastSeatGoesToExactlyOneOf32StudentsIn100Rounds() throws Exception {
        List<Long> students = students(32);
        long section = t.openSection(1);
        for (int round = 0; round < 100; round++) {
            reset(section);

            Map<String, Long> results = tally(together(allEnrol(students, section), 32));

            assertEquals(Map.of("OK", 1L, "FULL", 31L), results, "round " + round);
            assertCountersMatch(section);
            assertEquals(1, t.activeRows(section));
        }
    }

    @Test
    void c2TwoHundredStudentsFillExactlyThirtySeats() throws Exception {
        List<Long> students = students(200);
        long section = t.openSection(30);

        Map<String, Long> results = tally(together(allEnrol(students, section), 200));

        assertEquals(Map.of("OK", 30L, "FULL", 170L), results);
        assertEquals(30, t.activeRows(section));
        assertCountersMatch(section);
    }

    @Test
    void c3OneStudentGetsOneSectionOfACourseIn100Rounds() throws Exception {
        long student = t.student();
        long course = t.course("PAIR");
        long term = t.term(true);
        long first = t.section(course, term, 5);
        long second = t.section(course, term, 5);
        for (int round = 0; round < 100; round++) {
            reset(first, second);

            Map<String, Long> results = tally(together(List.of(
                    () -> service.enrol(as(student), student, first),
                    () -> service.enrol(as(student), student, second)), 2));

            assertEquals(Map.of("OK", 1L, "DUPLICATE_COURSE", 1L), results, "round " + round);
            assertEquals(1, t.activeRows(first) + t.activeRows(second));
        }
    }

    @Test
    void c4SeededMixOfEnrolDropAndCapacityNeverBreaksTheCount() throws Exception {
        Random random = new Random(20170101L);
        List<Long> students = students(40);
        List<Long> sections = List.of(t.openSection(5), t.openSection(5), t.openSection(5));
        List<Runnable> operations = new ArrayList<>();
        for (int i = 0; i < 900; i++) {
            long student = students.get(random.nextInt(students.size()));
            long section = sections.get(random.nextInt(sections.size()));
            int kind = random.nextInt(10);
            int capacity = random.nextInt(9);
            if (kind < 5) {
                operations.add(() -> service.enrol(as(student), student, section));
            } else if (kind < 8) {
                operations.add(() -> {
                    long id = t.number("SELECT COALESCE(MAX(id), 0) FROM enrolment"
                            + " WHERE student_id = ? AND section_id = ?", student, section);
                    if (id != 0) {
                        service.drop(as(student), id);
                    }
                });
            } else {
                operations.add(() -> service.setCapacity(admin, section, capacity));
            }
        }

        List<String> results = together(operations, 16);

        assertEquals(900, results.size());
        sections.forEach(this::assertCountersMatch);
        // A run in which everything was refused would leave the counts right too. About 450 enrolments,
        // 270 drops and 180 capacity changes are attempted; these are the ones that moved something.
        for (var minimum : Map.of("ENROL", 30, "DROP", 15, "CAPACITY", 5).entrySet()) {
            long done = t.number("SELECT COUNT(*) FROM audit_log WHERE action = ? AND outcome = 'OK'",
                    minimum.getKey());
            System.out.println("C4 " + engine() + " " + minimum.getKey() + " succeeded " + done);
            assertTrue(done >= minimum.getValue(), minimum.getKey() + " succeeded only " + done + " times");
        }
    }

    /** Without the row lock the same harness must oversell; otherwise C1 to C4 prove nothing. */
    @Test
    void c5ControlWithoutTheLockOversells() throws Exception {
        List<Long> students = students(8);
        long section = t.openSection(1);
        CyclicBarrier allHaveRead = new CyclicBarrier(students.size());
        List<Runnable> tasks = students.stream().<Runnable>map(student -> () -> {
            try (Connection c = t.db.dataSource().getConnection()) {
                int taken;
                int capacity;
                try (PreparedStatement read = c.prepareStatement(
                        "SELECT seats_taken, capacity FROM section WHERE id = ?")) {
                    read.setLong(1, section);
                    try (ResultSet row = read.executeQuery()) {
                        row.next();
                        taken = row.getInt(1);
                        capacity = row.getInt(2);
                    }
                }
                allHaveRead.await(30, TimeUnit.SECONDS);
                if (taken < capacity) {
                    try (Statement write = c.createStatement()) {
                        // Update before insert: MySQL's shared foreign key locks would otherwise deadlock.
                        write.executeUpdate("UPDATE section SET seats_taken = " + (taken + 1)
                                + " WHERE id = " + section);
                        write.executeUpdate("INSERT INTO enrolment (student_id, section_id, status) VALUES ("
                                + student + ", " + section + ", 'ENROLLED')");
                    }
                }
                c.commit();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }).toList();

        together(tasks, 8);

        assertEquals(1, t.seatsTaken(section));
        assertTrue(t.activeRows(section) > 1, "the unlocked version must sell the seat more than once");
    }

    @Test
    void c6EnrolWhileThePrerequisiteGradeIsLoweredMatchesASerialOrder() throws Exception {
        long student = t.student();
        long basics = t.course("BASE");
        long advanced = t.course("NEXT");
        t.update("INSERT INTO prerequisite (course_id, required_course_id, min_points) VALUES (?, ?, 2.0)",
                advanced, basics);
        long term = t.term(true);
        long done = t.section(basics, term, 5);
        long target = t.section(advanced, term, 5);
        Actor instructor = new Actor(t.number("SELECT instructor_id FROM section WHERE id = ?", done),
                Role.INSTRUCTOR, null);
        service.enrol(as(student), student, done);
        long graded = t.number("SELECT id FROM enrolment WHERE student_id = ? AND section_id = ?", student, done);
        GradeService grades = new GradeService(t.db.tx());
        for (int round = 0; round < 100; round++) {
            reset(target);
            t.update("UPDATE enrolment SET grade = 'B' WHERE id = ?", graded);

            List<String> results = together(List.of(
                    () -> grades.setGrade(instructor, graded, "D", "B"),
                    () -> service.enrol(as(student), student, target)), 2);

            assertEquals("OK", results.get(0), "the grade change always succeeds, round " + round);
            assertTrue(List.of("OK", "PREREQUISITE").contains(results.get(1)), "round " + round + " " + results);
            assertEquals(results.get(1).equals("OK") ? 1 : 0, t.activeRows(target), "round " + round);
            assertCountersMatch(target);
        }
    }

    @Test
    void c7OppositeLockOrderDeadlocksIsRetriedAndBothFinish() throws Exception {
        long a = t.openSection(5);
        long b = t.openSection(5);
        List<SQLException> retried = new CopyOnWriteArrayList<>();
        // The pauses are real: with none, the victim takes its first lock back before the other side runs, and
        // under load C7 failed in about one run of six.
        Tx tx = new Tx(t.db.dataSource(), t.db.dialect(), System::nanoTime, Concurrency::pause, retried::add);
        CyclicBarrier bothHoldOne = new CyclicBarrier(2);

        together(List.of(() -> takeBoth(tx, a, b, bothHoldOne), () -> takeBoth(tx, b, a, bothHoldOne)), 2);

        assertEquals(2, t.seatsTaken(a));
        assertEquals(2, t.seatsTaken(b));
        int deadlock = engine() == TestDb.Engine.MYSQL ? 1213 : 40001;
        assertEquals(java.util.Set.of(deadlock),
                retried.stream().map(SQLException::getErrorCode).collect(Collectors.toSet()));
    }

    private static void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private void takeBoth(Tx tx, long first, long second, CyclicBarrier bothHoldOne) {
        AtomicInteger attempt = new AtomicInteger();
        tx.run(c -> {
            SectionRepo.lock(c, first);
            SectionRepo.addSeats(c, first, 1);
            if (attempt.getAndIncrement() == 0) {
                try {
                    bothHoldOne.await(30, TimeUnit.SECONDS);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }
            SectionRepo.lock(c, second);
            SectionRepo.addSeats(c, second, 1);
            return null;
        });
    }

    @Test
    void c8FailureOnEveryAttemptSavesNothing() {
        long student = t.student();
        long section = t.openSection(2);
        boolean mysql = t.db.dialect() == Dialect.MYSQL;
        AtomicInteger retries = new AtomicInteger();
        Tx failing = new Tx(FaultyDataSource.failingCommit(t.db.dataSource(),
                new SQLException("injected deadlock", "40001", mysql ? 1213 : 40001)),
                t.db.dialect(), System::nanoTime, millis -> { }, e -> retries.incrementAndGet());

        assertThrows(BusyException.class,
                () -> new EnrolmentService(failing).enrol(as(student), student, section));

        assertEquals(3, retries.get());
        assertEquals(0, t.seatsTaken(section));
        assertEquals(0, t.activeRows(section));
        assertEquals(0, t.number("SELECT COUNT(*) FROM audit_log WHERE outcome = 'OK'"));
    }

    @Test
    void c8LockHeldPastTheLimitIsBusyAndThePoolStaysUsable() throws SQLException {
        long student = t.student();
        long section = t.openSection(2);
        try (Connection holder = t.db.dataSource().getConnection()) {
            SectionRepo.lock(holder, section);

            assertThrows(BusyException.class, () -> service.enrol(as(student), student, section));

            holder.rollback();
        }
        assertEquals(0, t.activeRows(section));
        assertEquals(0, t.number("SELECT COUNT(*) FROM audit_log WHERE outcome = 'OK'"));

        service.enrol(as(student), student, section);
        assertEquals(1, t.seatsTaken(section));
    }

    private long enrolmentId(long student, long section) {
        return t.number("SELECT id FROM enrolment WHERE student_id = ? AND section_id = ?", student, section);
    }

    private Actor teacherOf(long section) {
        return new Actor(t.number("SELECT instructor_id FROM section WHERE id = ?", section), Role.INSTRUCTOR, null);
    }

    /**
     * C6 cannot tell whether the student lock is there, because either result is a serial one. Here another
     * transaction holds that row, so a change that skips the lock finishes at once and fails the test.
     */
    @Test
    void droppingAndGradingWaitForTheStudentRow() throws Exception {
        long student = t.student();
        long dropped = t.openSection(5);
        long graded = t.openSection(5);
        service.enrol(as(student), student, dropped);
        service.enrol(as(student), student, graded);
        long dropId = enrolmentId(student, dropped);
        long gradeId = enrolmentId(student, graded);
        Actor teacher = teacherOf(graded);

        try (ExecutorService pool = Executors.newFixedThreadPool(2);
                Connection holder = t.db.dataSource().getConnection()) {
            StudentRepo.lock(holder, student);
            Future<?> drop = pool.submit(() -> service.drop(as(student), dropId));
            Future<?> grade = pool.submit(() -> new GradeService(t.db.tx()).setGrade(teacher, gradeId, "B", ""));
            Thread.sleep(700);
            boolean dropWaited = !drop.isDone();
            boolean gradeWaited = !grade.isDone();
            holder.rollback();
            drop.get(30, TimeUnit.SECONDS);
            grade.get(30, TimeUnit.SECONDS);

            assertTrue(dropWaited, "drop must lock the student row");
            assertTrue(gradeWaited, "a grade change must lock the student row");
        }
        assertEquals(0, t.activeRows(dropped));
        assertEquals(1, t.number("SELECT COUNT(*) FROM enrolment WHERE id = ? AND grade = 'B'", gradeId));
    }

    @Test
    void theSameRequestSentEightTimesAtOnceMovesOneSeat() throws Exception {
        long student = t.student();
        long section = t.openSection(5);
        for (int round = 0; round < 25; round++) {
            assertEquals(Map.of("OK", 8L), tally(together(
                    Collections.nCopies(8, () -> service.enrol(as(student), student, section)), 8)));
            assertEquals(1, t.activeRows(section), "round " + round);
            assertCountersMatch(section);

            long id = enrolmentId(student, section);
            assertEquals(Map.of("OK", 8L), tally(together(
                    Collections.nCopies(8, () -> service.drop(as(student), id)), 8)));
            assertEquals(0, t.activeRows(section), "round " + round);
            assertCountersMatch(section);
        }
        assertEquals(50, t.number("SELECT COUNT(*) FROM audit_log WHERE outcome = 'OK'"));
    }

    @Test
    void aGradeRacingADropNeverLeavesADroppedGradedRow() throws Exception {
        long student = t.student();
        long section = t.openSection(5);
        service.enrol(as(student), student, section);
        long id = enrolmentId(student, section);
        Actor teacher = teacherOf(section);
        GradeService grades = new GradeService(t.db.tx());
        for (int round = 0; round < 50; round++) {
            t.update("UPDATE enrolment SET status = 'ENROLLED', grade = NULL WHERE id = ?", id);
            t.update("UPDATE section SET seats_taken = 1 WHERE id = ?", section);

            List<String> results = together(List.of(
                    () -> grades.setGrade(teacher, id, "A", ""), () -> service.drop(as(student), id)), 2);

            assertTrue(List.of(List.of("OK", "GRADED"), List.of("INVALID", "OK")).contains(results),
                    "round " + round + " " + results);
            assertEquals(0, t.number("SELECT COUNT(*) FROM enrolment WHERE status = 'DROPPED' AND grade IS NOT NULL"));
            assertCountersMatch(section);
        }
    }

    @Test
    void ofTwoGradersWithTheSameFormOneIsStale() throws Exception {
        long student = t.student();
        long section = t.openSection(5);
        service.enrol(as(student), student, section);
        long id = enrolmentId(student, section);
        Actor teacher = teacherOf(section);
        GradeService grades = new GradeService(t.db.tx());
        for (int round = 0; round < 50; round++) {
            t.update("UPDATE enrolment SET grade = NULL WHERE id = ?", id);

            assertEquals(Map.of("OK", 1L, "STALE", 1L), tally(together(List.of(
                    () -> grades.setGrade(teacher, id, "A", ""),
                    () -> grades.setGrade(teacher, id, "C", "")), 2)), "round " + round);
        }
    }

    /** The other tests pass under MySQL's defaults too, only slower, so the settings are read back. */
    @Test
    void connectionsUseReadCommittedAndAShortLockWait() throws SQLException {
        try (Connection c = t.db.dataSource().getConnection()) {
            assertEquals(Connection.TRANSACTION_READ_COMMITTED, c.getTransactionIsolation());
        }
        if (engine() == TestDb.Engine.MYSQL) {
            assertEquals(2, t.number("SELECT @@SESSION.innodb_lock_wait_timeout"));
        }
    }
}
