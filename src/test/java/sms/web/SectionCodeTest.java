package sms.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.http.HttpResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import sms.Browser;

/** Two sections of one course in one term must never look alike. */
class SectionCodeTest extends WebFixture {
    private long first;
    private long second;
    private String term;

    @BeforeEach
    void twoSectionsOfOneCourse() {
        long course = t.course("TWIN");
        long termId = t.term(true);
        first = t.section(course, termId, 5);
        second = t.section(course, termId, 5);
        t.update("UPDATE section SET instructor_id = (SELECT id FROM app_user WHERE username = 'ivy') WHERE id = ?",
                first);
        t.update("UPDATE section SET instructor_id = (SELECT id FROM app_user WHERE username = 'ian') WHERE id = ?",
                second);
        term = "T" + t.number("SELECT CAST(SUBSTRING(code, 2) AS INT) FROM term WHERE id = ?", termId);
    }

    private static void assertContains(String page, String... parts) {
        for (String part : parts) {
            assertTrue(page.contains(part), part + " is missing from\n" + page);
        }
    }

    @Test
    void theListShowsEachCodeWithItsInstructorAndNamesItOnEveryControl() throws Exception {
        String page = signedIn("root").get("/sections").body();

        assertContains(page, "<strong>TWIN-01</strong>", "<strong>TWIN-02</strong>",
                "<td data-label=\"Instructor\">ivy</td>", "<td data-label=\"Instructor\">ian</td>");
        for (String code : new String[] {"TWIN-01", "TWIN-02"}) {
            String name = code + ", " + term;
            assertContains(page, "aria-label=\"Roster of " + name + "\"", "aria-label=\"Capacity of " + name + "\"",
                    "aria-label=\"Set capacity of " + name + "\"",
                    "aria-label=\"Student number to enrol in " + name + "\"", "aria-label=\"Enrol in " + name + "\"");
        }
    }

    @Test
    void messagesRosterTranscriptAndRefusalsUseTheCode() throws Exception {
        Browser root = signedIn("root");
        root.post("/sections/" + second + "/enrol", "studentNumber=s2");

        assertContains(root.get("/sections").body(),
                "Enrolled s2, Student 2, in TWIN-02 Course TWIN, " + term + ".");
        assertContains(root.get("/sections/" + second + "/roster").body(), "<title>Roster TWIN-02, " + term
                + "</title>", "<h1>TWIN-02 Course TWIN, " + term + "</h1>", "Instructor: ian",
                "aria-label=\"Drop s2 from TWIN-02\"");
        assertContains(root.get("/students/" + bob + "/transcript").body(), "<td>TWIN-02</td>");
        t.update("UPDATE section SET capacity = 1 WHERE id = ?", second);
        HttpResponse<String> full = root.post("/sections/" + second + "/enrol", "studentNumber=s1");
        assertEquals(409, full.statusCode());
        assertContains(full.body(), "TWIN-02 is full.");
    }

    @Test
    void theStudentsButtonsAndTheInstructorsGradeControlsNameTheSection() throws Exception {
        Browser ann = signedIn("ann");
        ann.post("/sections/" + first + "/enrol", "");

        assertContains(ann.get("/sections").body(), "aria-label=\"Drop TWIN-01, " + term + "\"",
                "aria-label=\"Enrol in TWIN-02, " + term + "\"");
        assertContains(signedIn("ivy").get("/sections/" + first + "/roster").body(),
                "aria-label=\"Grade for Student 1 in TWIN-01\"", "aria-label=\"Save grade for Student 1 in TWIN-01\"");
    }
}
