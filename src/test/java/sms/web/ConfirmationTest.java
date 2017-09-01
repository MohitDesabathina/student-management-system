package sms.web;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import sms.Browser;

/** Every successful change says once what it changed. */
class ConfirmationTest extends WebFixture {
    private static final Pattern MESSAGE = Pattern.compile("<p class=\"flash\" role=\"status\">([^<]*)</p>");

    private static String message(Browser browser, String path) throws Exception {
        Matcher matcher = MESSAGE.matcher(browser.get(path).body());
        return matcher.find() ? matcher.group(1) : "";
    }

    private String course(long sectionId) {
        return "C" + t.number("SELECT CAST(SUBSTRING(c.code, 2) AS INT) FROM section s"
                + " JOIN course c ON c.id = s.course_id WHERE s.id = ?", sectionId);
    }

    private String sectionName(long sectionId) {
        String code = course(sectionId);
        long term = t.number("SELECT CAST(SUBSTRING(m.code, 2) AS INT) FROM section s"
                + " JOIN term m ON m.id = s.term_id WHERE s.id = ?", sectionId);
        return code + "-01 Course " + code + ", T" + term;
    }

    @Test
    void aStudentIsToldOnceWhatTheyEnrolledInAndDropped() throws Exception {
        Browser ann = signedIn("ann");
        String name = sectionName(otherSection);

        ann.post("/sections/" + otherSection + "/enrol", "");

        assertEquals("Enrolled in " + name + ".", message(ann, "/sections"));
        assertEquals("", message(ann, "/sections"), "shown once");
        ann.post("/sections/" + otherSection + "/enrol", "");
        assertEquals("You are already enrolled in " + name + "; nothing changed.", message(ann, "/sections"));

        String drop = "/enrolments/" + t.number("SELECT id FROM enrolment WHERE student_id = ? AND section_id = ?",
                ann(), otherSection) + "/drop";
        ann.post(drop, "");
        assertEquals("Dropped " + name + ".", message(ann, "/sections"));
        ann.post(drop, "");
        assertEquals("You had already dropped " + name + "; nothing changed.", message(ann, "/sections"));
    }

    private long ann() {
        return ann;
    }

    @Test
    void theAdminIsToldWhoAndWhichSection() throws Exception {
        Browser root = signedIn("root");
        String name = sectionName(section);

        root.post("/sections/" + section + "/enrol", "studentNumber=s2");
        assertEquals("Enrolled s2, Student 2, in " + name + ".", message(root, "/sections"));

        root.post("/enrolments/" + annsEnrolment + "/drop", "");
        assertEquals("Dropped s1, Student 1, from " + name + ".", message(root, "/sections"));

        root.post("/sections/" + section + "/capacity", "capacity=7");
        assertEquals("Capacity of " + name + " changed from 5 to 7.", message(root, "/sections"));
        root.post("/sections/" + section + "/capacity", "capacity=7");
        assertEquals("Capacity of " + name + " is already 7; nothing changed.", message(root, "/sections"));
    }

    @Test
    void theInstructorIsToldWhoseGradeChanged() throws Exception {
        Browser ivy = signedIn("ivy");
        String path = "/enrolments/" + annsEnrolment + "/grade";
        String roster = "/sections/" + section + "/roster";
        String name = sectionName(section);

        ivy.post(path, "grade=B&expectedGrade=&sectionId=" + section);
        assertEquals("Grade for s1, Student 1, in " + name + " changed from none to B.", message(ivy, roster));
        ivy.post(path, "grade=B&expectedGrade=B&sectionId=" + section);
        assertEquals("Grade for s1, Student 1, in " + name + " is already B; nothing changed.",
                message(ivy, roster));
    }

    @Test
    void aRefusedChangeLeavesNoSuccessMessage() throws Exception {
        Browser root = signedIn("root");

        assertEquals(409, root.post("/sections/" + section + "/capacity", "capacity=0").statusCode());

        assertEquals("", message(root, "/sections"));
    }
}
