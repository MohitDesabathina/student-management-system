package sms.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import org.junit.jupiter.api.Test;
import sms.Browser;
import sms.CapturedLog;
import sms.repo.SectionRepo;

/** An operator who sees a 503 or 500 finds it in the log, and the log names nobody. */
class LoggingTest extends WebFixture {
    @Test
    void aBusyAnswerIsLoggedWithCodeAttemptSqlStateAndRoute() throws Exception {
        Browser ann = signedIn("ann");
        try (Connection holder = t.db.dataSource().getConnection(); CapturedLog log = new CapturedLog()) {
            SectionRepo.lock(holder, otherSection);

            assertEquals(503, ann.post("/sections/" + otherSection + "/enrol", "").statusCode());
            holder.rollback();

            String line = only(log, "503 ");
            assertTrue(line.matches(".*503 code=BUSY attempt=[2-4] sqlState=HYT00 route=POST /sections/\\{id}/enrol"),
                    line);
            assertTrue(log.lines().stream().anyMatch(l -> l.contains("retry attempt=1 sqlState=HYT00")),
                    log.lines().toString());
            assertNoPersonalData(log);
        }
    }

    @Test
    void anUnavailableDatabaseIsLogged() throws Exception {
        Browser ann = signedIn("ann");
        t.db.close();
        try (CapturedLog log = new CapturedLog()) {
            assertEquals(503, ann.get("/sections").statusCode());

            String line = only(log, "503 ");
            assertTrue(line.matches(".*503 code=UNAVAILABLE attempt=1 sqlState=\\S+ route=GET /sections"), line);
            assertNoPersonalData(log);
        }
    }

    @Test
    void anUnexpectedErrorIsLoggedWithoutItsMessage() throws Exception {
        Browser root = signedIn("root");
        t.update("DROP TABLE prerequisite");
        try (CapturedLog log = new CapturedLog()) {
            assertEquals(500, root.post("/sections/" + otherSection + "/enrol", "studentNumber=s1").statusCode());

            String line = only(log, "500 ");
            assertTrue(line.matches(".*500 type=DatabaseException sqlState=\\S+ errorCode=\\d+ "
                    + "route=POST /sections/\\{id}/enrol"), line);
            assertFalse(log.lines().toString().contains("SELECT "), "SQL and its values stay out of the log");
            assertNoPersonalData(log);
        }
    }

    @Test
    void thePoolMayStillWarnWhileTheAppRuns() {
        assertTrue(org.slf4j.LoggerFactory.getLogger("com.zaxxer.hikari.pool.HikariPool").isWarnEnabled());
    }

    private static String only(CapturedLog log, String marker) {
        var found = log.lines().stream().filter(line -> line.contains(marker)).toList();
        assertEquals(1, found.size(), log.lines().toString());
        return found.getFirst();
    }

    private static void assertNoPersonalData(CapturedLog log) {
        String all = String.join("\n", log.lines());
        for (String personal : new String[] {"\\bann\\b", "pw-", "Student 1", "example\\.test", "\\broot\\b"}) {
            assertFalse(java.util.regex.Pattern.compile(personal).matcher(all).find(), personal + " in " + all);
        }
    }
}
