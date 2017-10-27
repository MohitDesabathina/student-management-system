package sms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import io.javalin.Javalin;
import java.net.URI;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import sms.db.Database;
import sms.domain.Role;
import sms.service.PasswordHasher;
import sms.web.WebApp;

/** The database goes away and comes back while the app keeps running. */
@Tag("mysql")
@EnabledIfEnvironmentVariable(named = "MYSQL_TEST_URL", matches = ".+")
class MySqlOutageIT {
    @Test
    void requestsGet503WhileTheDatabaseIsGoneAndWorkAgainWithoutARestart() throws Exception {
        whileTheAppRunsThroughAProxy((proxy, admin) -> {
            proxy.down();
            assertEquals(503, admin.get("/admin/audit").statusCode());
            assertEquals(503, admin.get("/sections").statusCode());

            proxy.up();
            assertRecovers(admin);
        });
    }

    /** The URL names no timeout, so the bound is the app's own. */
    @Test
    void aDatabaseThatStopsAnsweringIsA503InBoundedTimeNotARequestThatHangs() throws Exception {
        whileTheAppRunsThroughAProxy((proxy, admin) -> {
            proxy.stall();
            // Enough requests to take every pooled connection, then more: none may wait for ever.
            try (ExecutorService pool = Executors.newFixedThreadPool(6)) {
                List<Future<Integer>> statuses = pool.invokeAll(
                        Collections.nCopies(6, () -> admin.get("/admin/audit").statusCode()), 25, TimeUnit.SECONDS);
                for (Future<Integer> status : statuses) {
                    assertFalse(status.isCancelled(), "a request was still waiting after 25 s");
                    assertEquals(503, status.get());
                }
            } finally {
                proxy.up();
            }
            assertRecovers(admin);
        });
    }

    private interface Scenario {
        void run(TcpProxy proxy, Browser admin) throws Exception;
    }

    /** The pool does not test a connection used in the last 500 ms, so dead ones may still answer 503. */
    private static void assertRecovers(Browser admin) throws Exception {
        int status = 503;
        for (int i = 0; i < 100 && status == 503; i++) {
            status = admin.get("/admin/audit").statusCode();
            Thread.sleep(status == 503 ? 200 : 0);
        }
        assertEquals(200, status, "must recover without a restart");
    }

    private static void whileTheAppRunsThroughAProxy(Scenario scenario) throws Exception {
        String url = System.getenv("MYSQL_TEST_URL");
        URI target = URI.create(url.substring("jdbc:".length()));
        PasswordHasher hasher = new PasswordHasher(10);
        try (TestDb t = TestDb.create(TestDb.Engine.MYSQL); TcpProxy proxy = new TcpProxy(target.getPort())) {
            t.user("root", hasher.hash("pw-root"), Role.ADMIN, null);
            String through = url.replace(target.getAuthority(), "127.0.0.1:" + proxy.port());
            try (Database db = Database.open(through, System.getenv("MYSQL_TEST_USER"),
                    System.getenv("MYSQL_TEST_PASSWORD"), 4, 3_000)) {
                Javalin app = WebApp.start(db, hasher, 0);
                try {
                    Browser admin = new Browser(app.port());
                    assertEquals(303, admin.signIn("root", "pw-root").statusCode());
                    assertEquals(200, admin.get("/admin/audit").statusCode());
                    scenario.run(proxy, admin);
                } finally {
                    app.stop();
                }
            }
        }
    }
}
