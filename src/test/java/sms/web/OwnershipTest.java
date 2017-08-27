package sms.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import sms.Browser;

/** Changing an id in the URL or form must not reach another user's records. */
class OwnershipTest extends WebFixture {
    @Test
    void aStudentCannotDropAnotherStudentsEnrolment() throws Exception {
        assertEquals(403, signedIn("ann").post("/enrolments/" + bobsEnrolment + "/drop", "").statusCode());
        assertEquals(403, signedIn("ann").post("/enrolments/999999/drop", "").statusCode());

        assertEquals(1, t.seatsTaken(otherSection));
    }

    @Test
    void aStudentIdInTheFormIsIgnoredForStudents() throws Exception {
        signedIn("ann").post("/sections/" + otherSection + "/enrol", "studentNumber=s2&studentId=" + bob);

        assertEquals(1, t.number("SELECT COUNT(*) FROM enrolment WHERE section_id = ? AND student_id = ?",
                otherSection, ann), "ann enrolled herself");
        assertEquals(2, t.activeRows(otherSection));
    }

    @Test
    void anInstructorSeesOnlyTheirOwnRosterAndTheRefusalIsLogged() throws Exception {
        Browser ivy = signedIn("ivy");

        assertTrue(ivy.get("/sections/" + section + "/roster").body().contains("Student 1"));
        assertEquals(403, ivy.get("/sections/" + otherSection + "/roster").statusCode());
        assertEquals(403, ivy.get("/sections/999999/roster").statusCode(), "ids are not revealed");
        assertEquals(2, auditRows("ROSTER", "REFUSED"));

        String sections = ivy.get("/sections").body();
        assertTrue(sections.contains("/sections/" + section + "/roster"));
        assertFalse(sections.contains("/sections/" + otherSection + "/roster"));
    }

    @Test
    void theAdminSeesAnyRosterAndCanDropFromIt() throws Exception {
        Browser root = signedIn("root");

        String roster = root.get("/sections/" + otherSection + "/roster").body();

        assertTrue(roster.contains("/enrolments/" + bobsEnrolment + "/drop"));
        assertEquals(404, root.get("/sections/999999/roster").statusCode());
        assertFalse(signedIn("ian").get("/sections/" + otherSection + "/roster").body().contains("/drop"));
    }

    @Test
    void namesAreEscapedOnThePage() throws Exception {
        t.update("UPDATE student SET full_name = '<script>alert(1)</script>' WHERE id = ?", ann);

        String roster = signedIn("root").get("/sections/" + section + "/roster").body();

        assertTrue(roster.contains("&lt;script&gt;"), roster);
        assertFalse(roster.contains("<script>"), roster);
    }

    @Test
    void aStudentReadsOnlyTheirOwnTranscript() throws Exception {
        Browser browser = signedIn("ann");

        assertTrue(browser.get("/sections").body().contains("/students/" + ann + "/transcript"));
        assertTrue(browser.get("/students/" + ann + "/transcript").body().contains("Student 1"));
        assertEquals(403, browser.get("/students/" + bob + "/transcript").statusCode());
        assertEquals(403, browser.get("/students/999999/transcript").statusCode());
        assertEquals(2, auditRows("TRANSCRIPT", "REFUSED"));
    }

    @Test
    void anInstructorGradesFromTheirRosterAndAStaleFormGets409() throws Exception {
        Browser ivy = signedIn("ivy");
        String path = "/enrolments/" + annsEnrolment + "/grade";
        assertTrue(ivy.get("/sections/" + section + "/roster").body().contains("action=\"" + path + "\""));

        var saved = ivy.post(path, "grade=B%2B&expectedGrade=");

        assertEquals(303, saved.statusCode());
        assertEquals("/sections/" + section + "/roster", saved.headers().firstValue("location").orElse(""));
        assertEquals(409, ivy.post(path, "grade=C&expectedGrade=").statusCode());
        assertEquals(422, ivy.post(path, "grade=Z&expectedGrade=B%2B").statusCode());
        assertEquals(403, ivy.post("/enrolments/" + bobsEnrolment + "/grade", "grade=A&expectedGrade=")
                .statusCode());
        assertFalse(signedIn("root").get("/sections/" + section + "/roster").body().contains("/grade\""));
    }
}
