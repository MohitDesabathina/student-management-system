package sms.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import sms.Browser;

/** Every page fits a phone, shares one stylesheet and offers a way back. */
class PageTest extends WebFixture {
    private static void assertDressed(HttpResponse<String> response) {
        String page = response.body();
        String where = response.uri() + "\n" + page;
        assertTrue(page.contains("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">"), where);
        assertTrue(page.contains("<link rel=\"stylesheet\" href=\"/style.css\">"), where);
    }

    @Test
    void allPagesAreStyledAndSizedForTheScreen() throws Exception {
        Browser root = signedIn("root");
        for (String path : new String[] {"/login", "/sections", "/sections/" + section + "/roster",
            "/students/" + ann + "/transcript", "/admin/audit", "/admin/import", "/admin/students",
            "/students/999999/transcript", "/no-such-page"}) {
            assertDressed(root.get(path));
        }
        HttpResponse<String> css = anonymous().get("/style.css");
        assertEquals(200, css.statusCode());
        assertTrue(css.headers().firstValue("content-type").orElse("").startsWith("text/css"));
        assertTrue(css.body().contains("prefers-color-scheme: dark"));
        assertTrue(css.body().contains(":focus-visible"));
    }

    @Test
    void anUnknownAddressIsAReadablePageWithAWayBack() throws Exception {
        HttpResponse<String> signedIn = signedIn("ann").get("/no-such-page");
        HttpResponse<String> visitor = anonymous().get("/no-such-page");

        assertEquals(404, signedIn.statusCode());
        assertTrue(signedIn.body().contains("<h1>Not found</h1>"), signedIn.body());
        assertTrue(signedIn.body().contains("href=\"/sections\""));
        assertEquals(404, visitor.statusCode());
        assertTrue(visitor.body().contains("href=\"/login\""), visitor.body());
    }

    @Test
    void anUnexpectedErrorIsAReadablePage() throws Exception {
        Browser root = signedIn("root");
        t.update("DROP TABLE prerequisite");

        HttpResponse<String> response = root.post("/sections/" + otherSection + "/enrol", "studentNumber=s1");

        assertEquals(500, response.statusCode());
        assertDressed(response);
        assertTrue(response.body().contains("<h1>Something went wrong</h1>"), response.body());
        assertTrue(response.body().contains("href=\"/sections\""));
    }

    @Test
    void errorHeadingsAreWordsAndAStaleGradeLinksBackToItsRoster() throws Exception {
        Browser ivy = signedIn("ivy");
        String path = "/enrolments/" + annsEnrolment + "/grade";
        String roster = "/sections/" + section + "/roster";
        assertTrue(ivy.get(roster).body().contains("name=\"sectionId\" value=\"" + section + "\""));
        ivy.post(path, "grade=B&expectedGrade=&sectionId=" + section);

        HttpResponse<String> stale = ivy.post(path, "grade=C&expectedGrade=&sectionId=" + section);

        assertEquals(409, stale.statusCode());
        assertTrue(stale.body().contains("<h1>The grade has changed</h1>"), stale.body());
        assertTrue(stale.body().contains("href=\"" + roster + "\""), stale.body());
    }
}
