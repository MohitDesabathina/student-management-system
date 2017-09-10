package sms.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import sms.Browser;

/** What the pages tell a person before they try something. */
class InterfaceTest extends WebFixture {
    private String enrolAction(long sectionId) {
        return "action=\"/sections/" + sectionId + "/enrol\"";
    }

    private String course(long sectionId) {
        return t.strings("SELECT c.code FROM section s JOIN course c ON c.id = s.course_id WHERE s.id = ?",
                sectionId).getFirst();
    }

    @Test
    void aFullSectionSaysSoToAStudentInPlaceOfTheButton() throws Exception {
        t.update("UPDATE section SET capacity = 1 WHERE id IN (?, ?)", section, otherSection);

        String page = signedIn("ann").get("/sections").body();

        assertFalse(page.contains(enrolAction(otherSection)), page);
        assertTrue(page.contains("<span class=\"muted\">Full</span>"), page);
        assertTrue(page.contains("action=\"/enrolments/" + annsEnrolment + "/drop\""), "her own seat: " + page);
    }

    @Test
    void theListSaysWhatEachCourseRequires() throws Exception {
        long advanced = t.openSection(5);
        t.update("INSERT INTO prerequisite (course_id, required_course_id, min_points)"
                + " SELECT a.course_id, r.course_id, 2.7 FROM section a, section r WHERE a.id = ? AND r.id = ?",
                advanced, section);
        t.update("INSERT INTO prerequisite (course_id, required_course_id, min_points)"
                + " SELECT a.course_id, r.course_id, 2.0 FROM section a, section r WHERE a.id = ? AND r.id = ?",
                advanced, otherSection);

        String page = signedIn("ann").get("/sections").body();

        String expected = "Requires " + course(section) + " (B- or better), " + course(otherSection)
                + " (C or better)";
        assertTrue(page.contains(expected), expected + " is missing from\n" + page);
        assertEquals(2, page.split("Requires ", -1).length, "only the course that has prerequisites");
    }

    @Test
    void everyPageSaysWhoIsSignedInAsTheAccountIsSpelled() throws Exception {
        Browser ann = anonymous();
        assertEquals(303, ann.signIn("ANN", "pw-ann").statusCode());

        for (String path : new String[] {"/sections", "/students/" + this.ann + "/transcript", "/admin/audit"}) {
            String page = ann.get(path).body();
            assertTrue(page.contains("Signed in as <strong>ann</strong>"), path + "\n" + page);
        }
        assertFalse(anonymous().get("/login").body().contains("Signed in as"));
    }

    @Test
    void signingInDiscardsAMessageLeftByThePreviousUserOfTheSession() throws Exception {
        Browser shared = signedIn("ann");
        assertEquals(303, shared.post("/sections/" + otherSection + "/enrol", "").statusCode());

        assertEquals(303, shared.signIn("bob", "pw-bob").statusCode());

        String page = shared.get("/sections").body();
        assertTrue(page.contains("Signed in as <strong>bob</strong>"), page);
        assertFalse(page.contains("class=\"flash\""), page);
    }
}
