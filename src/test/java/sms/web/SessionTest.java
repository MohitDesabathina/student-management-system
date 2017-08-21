package sms.web;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.javalin.Javalin;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;
import sms.Browser;

/** Sessions end when idle, and a shared browser keeps no copy of a signed-in page. */
class SessionTest extends WebFixture {
    @Test
    void theIdleLimitIsThirtyMinutes() {
        assertEquals(Duration.ofMinutes(30), WebApp.IDLE_TIMEOUT);
    }

    @Test
    void anIdleSessionIsSignedOut() throws Exception {
        Javalin shortLived = WebApp.start(t.db, hasher, 0, new ArrayList<>(), Duration.ofSeconds(2));
        try {
            Browser root = new Browser(shortLived.port());
            assertEquals(303, root.signIn("root", "pw-root").statusCode());
            assertEquals(200, root.get("/sections").statusCode());

            // Jetty counts whole seconds, so wait well past the limit.
            Thread.sleep(3_500);

            HttpResponse<String> after = root.get("/admin/audit");
            assertEquals(303, after.statusCode());
            assertEquals("/login", after.headers().firstValue("location").orElse(""));
        } finally {
            shortLived.stop();
        }
    }

    @Test
    void signedInPagesAreNeverStored() throws Exception {
        Browser root = signedIn("root");
        for (String path : new String[] {"/sections", "/students/" + ann + "/transcript",
            "/sections/" + section + "/roster", "/admin/audit", "/admin/import", "/students/999999/transcript",
            "/no-such-page"}) {
            assertEquals("no-store", root.get(path).headers().firstValue("cache-control").orElse(""), path);
        }
        assertEquals("no-store", signedIn("ann").get("/students/" + bob + "/transcript")
                .headers().firstValue("cache-control").orElse(""), "a refusal page too");
    }
}
