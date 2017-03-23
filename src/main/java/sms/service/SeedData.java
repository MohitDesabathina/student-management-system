package sms.service;

import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import sms.db.Database;
import sms.db.Schema;
import sms.repo.SeedRepo;

/** Synthetic demo data. The data repeats (fixed seed); the passwords do not. */
public final class SeedData {
    private static final long SEED = 20170101L;
    private static final int STUDENTS = 200;
    private static final int INSTRUCTORS = 5;
    private static final String[] FIRST = {"Asha", "Ben", "Carla", "Dev", "Elena", "Farid", "Grace", "Hiro",
        "Ines", "Jon", "Kemi", "Liam", "Mira", "Noor", "Omar", "Priya", "Quinn", "Rosa", "Sam", "Tara"};
    private static final String[] LAST = {"Abbott", "Banerjee", "Costa", "Diaz", "Eze", "Fischer", "Gupta",
        "Haddad", "Ito", "Jensen", "Khan", "Lopez", "Meyer", "Nair", "Okafor", "Park"};
    private static final String[] GRADES = {"A", "A-", "B+", "B", "B-", "C+", "C", "C-", "D", "F"};

    private record Course(String code, String title, int credits) {
    }

    /** {@code course} and {@code required} are positions in {@link #COURSES}. */
    private record Prerequisite(int course, int required, String minimumPoints) {
    }

    /** One graded course of a seeded student; {@code course} is a position in {@link #COURSES}. */
    private record Taken(int course, String grade) {
    }

    /** The first six have no prerequisite. */
    private static final List<Course> COURSES = List.of(
            new Course("CS101", "Programming I", 4), new Course("MA101", "Calculus I", 4),
            new Course("PH101", "Physics I", 4), new Course("EN101", "Academic Writing", 3),
            new Course("HI101", "World History", 3), new Course("EC101", "Microeconomics", 3),
            new Course("CS201", "Data Structures", 4), new Course("CS301", "Algorithms", 4),
            new Course("MA201", "Linear Algebra", 3), new Course("PH201", "Electromagnetism", 4),
            new Course("CS401", "Distributed Systems", 4), new Course("EC201", "Game Theory", 3));
    private static final int FIRST_YEAR = 6;
    private static final List<Prerequisite> PREREQUISITES = List.of(
            new Prerequisite(6, 0, "2.0"), new Prerequisite(7, 6, "2.0"), new Prerequisite(8, 1, "2.0"),
            new Prerequisite(9, 2, "2.0"), new Prerequisite(9, 1, "2.0"), new Prerequisite(10, 7, "2.0"),
            new Prerequisite(10, 8, "2.0"), new Prerequisite(11, 5, "2.7"));

    private SeedData() {
    }

    /**
     * Returns the generated username to password map; empty if data already exists. {@code keepLogins} gets
     * the map before anything is created, so a failure there leaves the database as it was.
     */
    public static Map<String, String> initialise(Database db, PasswordHasher hasher,
            Consumer<Map<String, String>> keepLogins) {
        boolean seeded = db.tx().run(c -> {
            if (!Schema.exists(c)) {
                return false;
            }
            Schema.verify(c);
            return true;
        });
        if (seeded) {
            return Map.of();
        }
        Map<String, String> logins = passwords();
        Map<String, String> hashes = new ConcurrentHashMap<>();
        // Hashing is deliberately slow, so spread it over the cores.
        logins.entrySet().parallelStream().forEach(e -> hashes.put(e.getKey(), hasher.hash(e.getValue())));
        keepLogins.accept(logins);
        db.tx().run(c -> {
            Schema.createTables(c);
            insert(c, hashes);
            Schema.markComplete(c);
            return null;
        });
        return logins;
    }

    private static Map<String, String> passwords() {
        SecureRandom random = new SecureRandom();
        List<String> users = new ArrayList<>();
        users.add("admin");
        for (int i = 1; i <= INSTRUCTORS; i++) {
            users.add("instructor" + i);
        }
        for (int i = 1; i <= STUDENTS; i++) {
            users.add(number(i));
        }
        Map<String, String> logins = new LinkedHashMap<>();
        for (String user : users) {
            byte[] bytes = new byte[12];
            random.nextBytes(bytes);
            logins.put(user, Base64.getUrlEncoder().encodeToString(bytes));
        }
        return logins;
    }

    private static String number(int i) {
        return String.format("s%04d", i);
    }

    private static void insert(Connection c, Map<String, String> hashes) throws SQLException {
        Random random = new Random(SEED);
        SeedRepo.user(c, "admin", hashes.get("admin"), "ADMIN", null);
        List<Long> instructors = new ArrayList<>();
        for (int i = 1; i <= INSTRUCTORS; i++) {
            String name = "instructor" + i;
            instructors.add(SeedRepo.user(c, name, hashes.get(name), "INSTRUCTOR", null));
        }
        List<Long> students = new ArrayList<>();
        for (int i = 1; i <= STUDENTS; i++) {
            String number = number(i);
            String name = FIRST[random.nextInt(FIRST.length)] + " " + LAST[random.nextInt(LAST.length)];
            long id = SeedRepo.student(c, number, name, number + "@example.test");
            SeedRepo.user(c, number, hashes.get(number), "STUDENT", id);
            students.add(id);
        }
        List<Long> courses = new ArrayList<>();
        for (Course course : COURSES) {
            courses.add(SeedRepo.course(c, course.code(), course.title(), course.credits()));
        }
        for (Prerequisite p : PREREQUISITES) {
            SeedRepo.prerequisite(c, courses.get(p.course()), courses.get(p.required()), p.minimumPoints());
        }
        long past = SeedRepo.term(c, "2016-FALL", LocalDate.of(2016, 9, 5), false);
        long open = SeedRepo.term(c, "2017-SPRING", LocalDate.of(2017, 1, 9), true);
        List<Set<Integer>> passed = gradedTerm(c, random, students, courses, instructors, past);
        openTerm(c, random, students, courses, instructors, passed, open);
    }

    /** Six sections of the first-year courses, every enrolment graded. Returns each student's passed courses. */
    private static List<Set<Integer>> gradedTerm(Connection c, Random random, List<Long> students,
            List<Long> courses, List<Long> instructors, long term) throws SQLException {
        List<List<Taken>> taken = new ArrayList<>();
        int[] counts = new int[FIRST_YEAR];
        for (int s = 0; s < students.size(); s++) {
            List<Taken> mine = new ArrayList<>();
            for (int course = 0; course < FIRST_YEAR; course++) {
                // The first demo student has passed CS101 with an A and nothing else in mathematics.
                boolean takes = s == 0 ? course == 0 : random.nextInt(3) == 0;
                if (takes) {
                    String grade = s == 0 ? "A" : GRADES[random.nextInt(GRADES.length)];
                    mine.add(new Taken(course, grade));
                    counts[course]++;
                }
            }
            taken.add(mine);
        }
        long[] sections = new long[FIRST_YEAR];
        for (int course = 0; course < FIRST_YEAR; course++) {
            sections[course] = SeedRepo.section(c, courses.get(course), term, 1,
                    instructors.get(course % INSTRUCTORS), Math.max(40, counts[course]), counts[course]);
        }
        List<Set<Integer>> passed = new ArrayList<>();
        for (int s = 0; s < students.size(); s++) {
            Set<Integer> mine = new HashSet<>();
            for (Taken entry : taken.get(s)) {
                SeedRepo.enrolment(c, students.get(s), sections[entry.course()], entry.grade());
                // "C or better", which every seeded prerequisite except EC201 asks for.
                if (List.of("A", "A-", "B+", "B", "B-", "C+", "C").contains(entry.grade())) {
                    mine.add(entry.course());
                }
            }
            passed.add(mine);
        }
        return passed;
    }

    /**
     * Fourteen open sections: all twelve courses plus a second CS101 and MA101. Students 11 and up
     * get one first-year course each where they can; the EN101 section keeps exactly one seat.
     */
    private static void openTerm(Connection c, Random random, List<Long> students, List<Long> courses,
            List<Long> instructors, List<Set<Integer>> passed, long term) throws SQLException {
        int[] courseOf = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 0, 1};
        List<List<Long>> members = new ArrayList<>();
        for (int i = 0; i < courseOf.length; i++) {
            members.add(new ArrayList<>());
        }
        for (int s = 10; s < students.size(); s++) {
            int course = random.nextInt(FIRST_YEAR);
            // Do not repeat a course already passed; the second section takes the even students.
            if (passed.get(s).contains(course)) {
                continue;
            }
            int section = course < 2 && s % 2 == 0 ? 12 + course : course;
            if (members.get(section).size() < 24) {
                members.get(section).add(students.get(s));
            }
        }
        for (int i = 0; i < courseOf.length; i++) {
            int taken = members.get(i).size();
            int capacity = i == 3 ? taken + 1 : 30;
            // Positions past the twelve courses are the second sections.
            int sectionNo = i < COURSES.size() ? 1 : 2;
            long section = SeedRepo.section(c, courses.get(courseOf[i]), term, sectionNo,
                    instructors.get(i % INSTRUCTORS), capacity, taken);
            for (long student : members.get(i)) {
                SeedRepo.enrolment(c, student, section, null);
            }
        }
    }
}
