package sms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static sms.Jar.assertExit;
import static sms.Jar.awaitPort;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import sms.db.Database;

/** The packaged jar killed while changes are in flight, on the lite file database and on MySQL. */
abstract class Crash {
    private static final int CLIENTS = 8;
    private static final Pattern ROSTER_LINK = Pattern.compile("/sections/\\d+/roster");
    /** Seats left, then capacity. */
    private static final Pattern SEATS = Pattern.compile("<span>(\\d+) of (\\d+)</span>");

    @TempDir
    Path runtime;

    abstract Map<String, String> settings();

    abstract Database open();

    abstract void deleteDatabase() throws IOException;

    /** The seeded students from s0011 on hold open-term enrolments, so the admin drops and enrols the first ten. */
    @Test
    void aKillUnderLoadKeepsEveryConfirmedChangeAndNoHalfOne() throws Exception {
        try (Jar jar = new Jar(settings())) {
            assertExit(jar.launch("init", "0"), 0, "Demo data created");
            String password = Jar.logins(runtime.resolve(
                    settings().containsKey("SMS_DB_URL") ? "demo-logins-full.txt" : "demo-logins.txt")).get("admin");
            long section = number("SELECT MIN(s.id) FROM section s JOIN term m ON m.id = s.term_id"
                    + " WHERE m.enrolment_open AND NOT EXISTS"
                    + " (SELECT 1 FROM prerequisite p WHERE p.course_id = s.course_id)");
            Process server = jar.launch("serve", "0");
            int port = awaitPort(server);
            AtomicInteger confirmed = new AtomicInteger();
            int inFlight = 0;

            try (ExecutorService pool = Executors.newFixedThreadPool(CLIENTS)) {
                List<Future<Long>> clients = new ArrayList<>();
                for (int student = 1; student <= CLIENTS; student++) {
                    int id = student;
                    clients.add(pool.submit(() -> toggle(port, password, section, id, confirmed)));
                }
                long deadline = System.nanoTime() + 30_000_000_000L;
                while (confirmed.get() < 100 && System.nanoTime() < deadline) {
                    Thread.sleep(5);
                }
                long killedAt = System.nanoTime();
                Jar.kill(server);
                for (Future<Long> client : clients) {
                    if (client.get() - killedAt < 0) {
                        inFlight++;
                    }
                }
            }

            assertTrue(inFlight > 0, "no change was waiting for its answer when the server was killed");

            assertTrue(confirmed.get() >= 100, "only " + confirmed + " changes before the kill");
            assertEquals(0, number("SELECT COUNT(*) FROM section s WHERE s.seats_taken <> (SELECT COUNT(*)"
                    + " FROM enrolment e WHERE e.section_id = s.id AND e.status = 'ENROLLED')"));
            long logged = number("SELECT COUNT(*) FROM audit_log WHERE outcome = 'OK'");
            assertTrue(logged >= confirmed.get() && logged <= confirmed.get() + CLIENTS,
                    logged + " logged, " + confirmed + " confirmed");
            assertEquals(number("SELECT COUNT(*) FROM audit_log WHERE action = 'ENROL' AND outcome = 'OK'")
                            - number("SELECT COUNT(*) FROM audit_log WHERE action = 'DROP' AND outcome = 'OK'"),
                    number("SELECT COUNT(*) FROM enrolment WHERE section_id = " + section
                            + " AND status = 'ENROLLED' AND student_id <= " + CLIENTS),
                    "active rows must equal the logged enrolments less the logged drops");
            // Read first: while the app runs, the lite database file is its alone.
            long sections = number("SELECT COUNT(*) FROM section");
            int restarted = awaitPort(jar.launch("serve", "0"));
            assertEverySectionAddsUp(restarted, password, sections);
        }
    }

    /** Recounts each section as the restarted app shows it: the seats it counts and the students it lists. */
    private static void assertEverySectionAddsUp(int port, String password, long sections) throws Exception {
        Browser admin = new Browser(port);
        assertEquals(303, admin.signIn("admin", password).statusCode());
        int recounted = 0;
        for (String row : admin.get("/sections").body().split("<tr>")) {
            Matcher roster = ROSTER_LINK.matcher(row);
            Matcher seats = SEATS.matcher(row);
            if (roster.find() && seats.find()) {
                String members = admin.get(roster.group()).body();
                assertEquals(Integer.parseInt(seats.group(2)) - Integer.parseInt(seats.group(1)),
                        members.split("<td data-label=\"Name\">", -1).length - 1, "seats taken in " + roster.group());
                recounted++;
            }
        }
        assertEquals(sections, recounted, "every section must be recounted");
    }

    @Test
    void aDatabaseOfAnotherVersionIsNotServed() throws Exception {
        try (Jar jar = new Jar(settings())) {
            assertExit(jar.launch("init", "0"), 0, "Demo data created");
            try (Database db = open(); Connection c = db.dataSource().getConnection();
                    Statement s = c.createStatement()) {
                s.executeUpdate("UPDATE schema_version SET version = 99");
                c.commit();
            }

            assertExit(jar.launch("serve", "0"), 1, "Database schema version is 99");
            assertExit(jar.launch("init", "0"), 1, "Database schema version is 99");
            assertEquals(200, number("SELECT COUNT(*) FROM student"));

            // The documented recovery: delete the database, then set up again.
            deleteDatabase();
            assertExit(jar.launch("init", "0"), 0, "Demo data created");
        }
    }

    /**
     * Enrols and drops one student until the server goes away, counting only answered changes. It sends
     * nothing but changes, so at any moment it is almost surely waiting for one.
     *
     * @return when the change that got no answer was sent
     */
    private static long toggle(int port, String password, long section, int student, AtomicInteger confirmed)
            throws Exception {
        Browser admin = new Browser(port);
        assertEquals(303, admin.signIn("admin", password).statusCode());
        String token = admin.token();
        String enrol = "/sections/" + section + "/enrol";
        String enrolForm = "csrf=" + token + "&studentNumber=s000" + student;
        assertEquals(303, admin.postRaw(enrol, enrolForm).statusCode());
        confirmed.incrementAndGet();
        // The enrolment row is reused after a drop, so its address stays the same.
        String roster = admin.get("/sections/" + section + "/roster").body();
        String drop = roster.substring(roster.indexOf("<td>s000" + student + "</td>"))
                .replaceAll("(?s).*?action=\"(/enrolments/\\d+/drop)\".*", "$1");
        long sent = System.nanoTime();
        try {
            while (true) {
                sent = System.nanoTime();
                assertEquals(303, admin.postRaw(drop, "csrf=" + token).statusCode());
                confirmed.incrementAndGet();
                sent = System.nanoTime();
                assertEquals(303, admin.postRaw(enrol, enrolForm).statusCode());
                confirmed.incrementAndGet();
            }
        } catch (IOException killed) {
            return sent;
        }
    }

    private long number(String sql) throws SQLException {
        try (Database db = open(); Connection c = db.dataSource().getConnection();
                Statement s = c.createStatement(); ResultSet r = s.executeQuery(sql)) {
            r.next();
            return r.getLong(1);
        }
    }
}
