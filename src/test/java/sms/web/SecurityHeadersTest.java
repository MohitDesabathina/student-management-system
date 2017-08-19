package sms.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import sms.Browser;
import sms.service.ImportService;

/** Every answer, whatever it says, tells the browser how little the page may do. */
class SecurityHeadersTest extends WebFixture {
    private static final List<String> EXPECTED = List.of(
            "content-security-policy: default-src 'none'; style-src 'self'; form-action 'self'; base-uri 'none';"
                    + " frame-ancestors 'none'",
            "x-frame-options: deny",
            "x-content-type-options: nosniff",
            "referrer-policy: no-referrer");

    private static void assertProtected(int status, HttpResponse<String> response) {
        assertEquals(status, response.statusCode(), response.uri().toString());
        String headers = response.headers().map().entrySet().stream()
                .map(e -> e.getKey() + ": " + String.join(",", e.getValue()))
                .reduce("", (all, line) -> all + line + "\n");
        assertCarries(headers, response.statusCode() + " " + response.uri());
    }

    private static void assertCarries(String headers, String where) {
        String lower = headers.toLowerCase(Locale.ROOT);
        for (String header : EXPECTED) {
            assertTrue(lower.contains(header), where + " lacks " + header + "\n" + headers);
        }
    }

    /** For requests that the test HTTP client refuses to send. */
    private String raw(String request) throws IOException {
        try (Socket socket = new Socket(InetAddress.getLoopbackAddress(), app.port())) {
            socket.setSoTimeout(10_000);
            socket.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
            return new String(socket.getInputStream().readAllBytes(), StandardCharsets.ISO_8859_1);
        }
    }

    @Test
    void pagesRedirectsStaticFilesAndErrorsAllCarryThem() throws Exception {
        Browser anonymous = anonymous();
        Browser ann = signedIn("ann");
        Browser root = signedIn("root");

        assertProtected(200, anonymous.get("/login"));
        assertProtected(303, anonymous.get("/sections"));
        assertProtected(200, anonymous.get("/style.css"));
        assertProtected(200, ann.get("/sections"));
        assertProtected(404, ann.get("/no-such-page"));
        assertProtected(403, ann.get("/admin/audit"));
        assertProtected(401, anonymous().post("/login", "username=ann&password=wrong"));
        assertProtected(413, root.upload("/admin/import", "x".repeat(2 * ImportService.MAX_BYTES)));
        t.update("DROP TABLE prerequisite");
        assertProtected(500, root.post("/sections/" + otherSection + "/enrol", "studentNumber=s1"));
    }

    @Test
    void requestsTurnedAwayBeforeAnyRouteCarryThemToo() throws Exception {
        for (String request : new String[] {
            "GET /sections HTTP/1.1\r\nHost: elsewhere.example\r\nConnection: close\r\n\r\n",
            "GET /a%00b HTTP/1.1\r\nHost: 127.0.0.1\r\nConnection: close\r\n\r\n"}) {
            String response = raw(request);

            assertTrue(response.startsWith("HTTP/1.1 400"), response);
            assertCarries(response.substring(0, response.indexOf("\r\n\r\n")), request.lines().findFirst().get());
        }
    }
}
