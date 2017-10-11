package sms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static sms.Jar.assertExit;
import static sms.Jar.awaitPort;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

/** The full profile as {@code run full} drives it: the packaged jar against a MySQL URL, with a restart. */
@Tag("mysql")
@EnabledIfEnvironmentVariable(named = "MYSQL_TEST_URL", matches = ".+")
class MySqlSmokeIT {
    @TempDir
    Path runtime;

    @Test
    void theJarSeedsServesAndKeepsAnEnrolmentAcrossAKill() throws Exception {
        TestDb.drop();
        Map<String, String> settings = new HashMap<>();
        settings.put("SMS_RUNTIME_DIR", runtime.toString());
        settings.put("SMS_DB_URL", System.getenv("MYSQL_TEST_URL"));
        settings.put("SMS_DB_USER", System.getenv("MYSQL_TEST_USER"));
        settings.put("SMS_DB_PASSWORD", System.getenv("MYSQL_TEST_PASSWORD"));
        try (Jar jar = new Jar(settings)) {
            assertExit(jar.launch("serve", "0"), 1, "Run setup first");
            assertExit(jar.launch("init", "0"), 0, "Demo data created");
            assertExit(jar.launch("init", "0"), 0, "left unchanged");
            Map<String, String> logins = Jar.logins(runtime.resolve("demo-logins-full.txt"));

            Process server = jar.launch("serve", "0");
            int port = awaitPort(server);
            Jar.assertLoopbackOnly(port);
            Jar.enrolOnce(port, logins);
            Jar.kill(server);

            assertEquals(2, Jar.enrolled(awaitPort(jar.launch("serve", "0")), logins));
        }
    }
}
