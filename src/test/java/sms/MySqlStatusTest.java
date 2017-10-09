package sms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MySqlStatusTest {
    @Test
    void withoutAUrlItIsNotRunNeverAPass() {
        String line = MySqlStatus.line(null, 0, 0);
        assertEquals("MYSQL: NOT RUN - no MYSQL_TEST_URL and no Docker. InnoDB behaviour is unproven.", line);
        assertEquals(line, MySqlStatus.line(" ", 0, 0));
    }

    @Test
    void allTestsPassing() {
        assertEquals("MYSQL: PASS (22 tests)", MySqlStatus.line("jdbc:mysql://x/y", 22, 0));
    }

    @Test
    void failuresOrNoTestsWithAUrlAreFailures() {
        assertEquals("MYSQL: FAIL (2 failures, 22 tests)", MySqlStatus.line("jdbc:mysql://x/y", 22, 2));
        assertEquals("MYSQL: FAIL - MYSQL_TEST_URL is set but no MySQL test ran",
                MySqlStatus.line("jdbc:mysql://x/y", 0, 0));
    }
}
