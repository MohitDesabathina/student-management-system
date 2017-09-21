package sms.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import sms.Browser;

/** Odd ids, methods and sessions, and a database error that the app does not expect. */
class ErrorPathTest extends WebFixture {
    @Test
    void idsThatAreNotUsableNumbersAreRefusedWithoutAServerError() throws Exception {
        Browser ann = signedIn("ann");
        Browser root = signedIn("root");

        assertEquals(422, ann.get("/students/99999999999999999999/transcript").statusCode());
        assertEquals(403, ann.get("/students/-1/transcript").statusCode());
        assertEquals(422, ann.post("/sections/x/enrol", "").statusCode());
        assertEquals(404, ann.post("/sections/999999/enrol", "").statusCode());
        assertEquals(422, root.post("/sections/" + section + "/enrol", "").statusCode(), "no student number");
        assertEquals(404, root.post("/sections/" + section + "/enrol", "studentNumber=999999").statusCode());
        assertEquals(422, root.post("/sections/" + section + "/capacity", "capacity=99999999999").statusCode());
        assertEquals(1, t.seatsTaken(section));
    }

    @Test
    void anUnexpectedDatabaseErrorIs500AndShowsNoSql() throws Exception {
        Browser root = signedIn("root");
        t.update("DROP TABLE prerequisite");

        HttpResponse<String> response = root.post("/sections/" + otherSection + "/enrol", "studentNumber=s1");

        assertEquals(500, response.statusCode());
        assertFalse(response.body().toLowerCase().contains("prerequisite"), response.body());
        assertFalse(response.body().contains("SQL"), response.body());
        assertEquals(1, t.seatsTaken(otherSection));
    }

    @Test
    void theTokenCountsOnlyInTheFormBody() throws Exception {
        Browser ann = signedIn("ann");
        String path = "/enrolments/" + annsEnrolment + "/drop";
        String token = ann.token();

        assertEquals(403, ann.postRaw(path + "?csrf=" + token, "").statusCode());
        assertEquals(403, ann.postRaw(path, "csrf=wrong&csrf=" + token).statusCode());
        assertEquals(1, t.seatsTaken(section));
    }

    @Test
    void theSessionIdChangesAtSignInAndDiesAtSignOut() throws Exception {
        HttpResponse<String> page = send("GET", "/login", null, "");
        String planted = cookie(page);
        String form = "csrf=" + token(page.body()) + "&username=root&password=pw-root";

        String session = cookie(send("POST", "/login", planted, form));

        assertNotEquals(planted, session);
        assertEquals(303, send("GET", "/admin/audit", planted, "").statusCode(), "the planted id is worthless");
        HttpResponse<String> audit = send("GET", "/sections", session, "");
        assertEquals(200, audit.statusCode());

        assertEquals(303, send("POST", "/logout", session, "csrf=" + token(audit.body())).statusCode());
        assertEquals(303, send("GET", "/sections", session, "").statusCode(), "a copied cookie no longer works");
    }

    @Test
    void headIsHeldToTheSameRolesAsGet() throws Exception {
        String page = "/login";
        HttpResponse<String> login = send("GET", page, null, "");
        String ann = cookie(send("POST", page, cookie(login),
                "csrf=" + token(login.body()) + "&username=ann&password=pw-ann"));

        assertEquals(403, send("HEAD", "/admin/audit", ann, "").statusCode());
        assertEquals(303, send("HEAD", "/admin/audit", null, "").statusCode());
    }

    private HttpResponse<String> send(String method, String path, String cookie, String form) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + app.port() + path))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .method(method, HttpRequest.BodyPublishers.ofString(form));
        if (cookie != null) {
            request.header("Cookie", cookie);
        }
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String cookie(HttpResponse<String> response) {
        return response.headers().firstValue("set-cookie").orElseThrow().split(";")[0];
    }

    private static String token(String page) {
        return page.replaceAll("(?s).*?name=\"csrf\" value=\"([^\"]+)\".*", "$1");
    }
}
