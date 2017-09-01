package sms.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import sms.Browser;

/** The administrator works with student numbers, never database ids, and no page lists every student. */
class AdminEnrolTest extends WebFixture {
    private String enrolPath() {
        return "/sections/" + section + "/enrol";
    }

    @Test
    void aNumberThatEqualsAnotherStudentsIdEnrolsTheStudentWithThatNumber() throws Exception {
        long numbered = t.insert("INSERT INTO student (student_number, full_name, email) VALUES (?, ?, ?)",
                String.valueOf(bob), "Nadia Numbered", "nadia@example.test");
        Browser root = signedIn("root");

        HttpResponse<String> response = root.post(enrolPath(), "studentNumber=" + bob);

        assertEquals(303, response.statusCode(), response.body());
        assertEquals(1, t.number("SELECT COUNT(*) FROM enrolment WHERE student_id = ? AND section_id = ?",
                numbered, section));
        assertEquals(0, t.number("SELECT COUNT(*) FROM enrolment WHERE student_id = ? AND section_id = ?",
                bob, section), "bob, whose id it is, stays out");
        String page = root.get("/sections").body();
        assertTrue(page.contains("Enrolled " + bob + ", Nadia Numbered, in "), page);
    }

    @Test
    void theNumberIgnoresCaseAndSurroundingSpaces() throws Exception {
        assertEquals(303, signedIn("root").post(enrolPath(), "studentNumber=+S2+").statusCode());

        assertEquals(2, t.activeRows(section));
    }

    @Test
    void anUnknownOrMissingNumberChangesNothingAndTheRefusalIsLogged() throws Exception {
        Browser root = signedIn("root");

        HttpResponse<String> unknown = root.post(enrolPath(), "studentNumber=s999");

        assertEquals(404, unknown.statusCode());
        assertTrue(unknown.body().contains("No student has the number s999."), unknown.body());
        assertEquals(422, root.post(enrolPath(), "studentNumber=").statusCode());
        assertEquals(422, root.post(enrolPath(), "studentNumber=" + "9".repeat(21)).statusCode());
        assertEquals(1, t.seatsTaken(section));
        assertEquals(3, auditRows("ENROL", "REFUSED"));
    }

    @Test
    void theSectionPageCarriesNoStudentList() throws Exception {
        String page = signedIn("root").get("/sections").body();

        assertTrue(page.contains("name=\"studentNumber\""), page);
        assertFalse(page.contains("Student 1"), page);
        assertFalse(page.contains("Student 2"), page);
        assertFalse(page.contains("<datalist"), page);
    }

    @Test
    void theLookupFindsOneStudentByNumberAndLinksToTheTranscript() throws Exception {
        Browser root = signedIn("root");
        assertTrue(root.get("/sections").body().contains("href=\"/admin/students\""));

        String found = root.get("/admin/students?number=S2").body();

        assertTrue(found.contains("Student 2"), found);
        assertTrue(found.contains("href=\"/students/" + bob + "/transcript\""), found);
        assertFalse(found.contains("Student 1"), found);
        HttpResponse<String> missing = root.get("/admin/students?number=s999");
        assertEquals(404, missing.statusCode());
        assertTrue(missing.body().contains("No student has the number s999."), missing.body());
        assertEquals(200, root.get("/admin/students").statusCode());
    }
}
