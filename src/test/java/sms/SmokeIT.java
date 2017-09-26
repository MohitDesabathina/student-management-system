package sms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static sms.Jar.assertExit;
import static sms.Jar.awaitPort;

import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Drives the packaged jar as a user would: init, serve, sign in, enrol, kill, restart. */
class SmokeIT {
    @TempDir
    Path runtime;

    @Test
    void enrolmentSurvivesAKilledProcessAndASecondCopyOrBusyPortIsRefused() throws Exception {
        try (Jar jar = new Jar(Map.of("SMS_RUNTIME_DIR", runtime.toString()))) {
            assertExit(jar.launch("serve", "0"), 1, "Run setup first");
            assertExit(jar.launch("init", "0"), 0, "Demo data created");
            assertExit(jar.launch("init", "0"), 0, "left unchanged");
            Map<String, String> logins = Jar.logins(runtime.resolve("demo-logins.txt"));

            Process server = jar.launch("serve", "0");
            int port = awaitPort(server);
            Jar.assertLoopbackOnly(port);
            assertExit(jar.launch("serve", "0"), 1, "in use by another copy");
            Jar.enrolOnce(port, logins);

            Jar.kill(server);
            try (ServerSocket busy = new ServerSocket()) {
                busy.bind(new InetSocketAddress("127.0.0.1", 0));
                assertExit(jar.launch("serve", String.valueOf(busy.getLocalPort())), 1,
                        "Port " + busy.getLocalPort() + " is already in use");
            }

            int restarted = awaitPort(jar.launch("serve", "0"));
            assertEquals(2, Jar.enrolled(restarted, logins), "the confirmed enrolment is still there");
        }
    }

    @Test
    void anUnreachableDatabaseIsNamedWithoutItsPasswordAndExits1() throws Exception {
        try (Jar jar = new Jar(Map.of("SMS_RUNTIME_DIR", runtime.toString(),
                "SMS_DB_URL", "jdbc:mysql://127.0.0.1:1/sms?password=in-the-url",
                "SMS_DB_USER", "sms", "SMS_DB_PASSWORD", "not-printed"))) {
            String output = assertExit(jar.launch("serve", "0"), 1,
                    "Cannot connect to the database at jdbc:mysql://127.0.0.1:1/sms.");

            assertFalse(output.contains("not-printed"), output);
            assertFalse(output.contains("in-the-url"), output);
            assertEquals(1, output.lines().count(), "the failure is said once, in plain words: " + output);
        }
    }

    /** The passwords exist only in that file, so a setup that cannot write it must create no data. */
    @Test
    void aSetupThatCannotWriteTheLoginsFileCanSimplyBeRunAgain() throws Exception {
        Path blocker = Files.createDirectories(runtime.resolve("demo-logins.txt").resolve("in-the-way"));
        try (Jar jar = new Jar(Map.of("SMS_RUNTIME_DIR", runtime.toString()))) {
            assertExit(jar.launch("init", "0"), 1, "Cannot write the demo logins");

            Files.delete(blocker);
            Files.delete(blocker.getParent());
            assertExit(jar.launch("init", "0"), 0, "Demo data created");

            Map<String, String> logins = Jar.logins(runtime.resolve("demo-logins.txt"));
            Browser admin = new Browser(awaitPort(jar.launch("serve", "0")));
            assertEquals(303, admin.signIn("admin", logins.get("admin")).statusCode());
        }
    }

    /** H2 reads ';' in its URL as the start of a setting. */
    @Test
    void aDataFolderWithASemicolonIsExplained() throws Exception {
        Path odd = runtime.resolve("a;b");
        try (Jar jar = new Jar(Map.of("SMS_RUNTIME_DIR", odd.toString()))) {
            for (String command : new String[] {"init", "serve"}) {
                String output = assertExit(jar.launch(command, "0"), 1, "contains ';'");

                assertTrue(output.contains("SMS_RUNTIME_DIR"), output);
                assertFalse(output.contains("Exception"), output);
            }
        }
        assertFalse(Files.exists(odd));
    }
}
