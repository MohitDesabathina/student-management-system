package sms;

/** The summary line that ends {@code verify full}. Missing MySQL is NOT RUN, never a pass. */
public final class MySqlStatus {
    private MySqlStatus() {
    }

    public static String line(String url, int tests, int failures) {
        if (url == null || url.isBlank()) {
            return "MYSQL: NOT RUN - no MYSQL_TEST_URL and no Docker. InnoDB behaviour is unproven.";
        }
        if (failures > 0) {
            return "MYSQL: FAIL (" + failures + " failures, " + tests + " tests)";
        }
        if (tests == 0) {
            return "MYSQL: FAIL - MYSQL_TEST_URL is set but no MySQL test ran";
        }
        return "MYSQL: PASS (" + tests + " tests)";
    }
}
