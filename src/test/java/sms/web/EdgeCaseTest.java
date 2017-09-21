package sms.web;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import sms.Browser;

/** Hostile, malformed and overlapping requests on the pages that repeat what someone typed or stored. */
class EdgeCaseTest extends WebFixture {
    private static final String IMAGE = "%3Cimg%20src%3Dx%3E";

    private String enrolPath() {
        return "/sections/" + section + "/enrol";
    }

    @Test
    void markupInANameOrNumberIsEscapedInMessagesLookupAndErrors() throws Exception {
        t.update("UPDATE student SET full_name = ? WHERE id = ?", "<img src=x onerror=alert(1)>", bob);
        Browser root = signedIn("root");
        assertEquals(303, root.post(enrolPath(), "studentNumber=s2").statusCode());

        List<String> pages = List.of(root.get("/sections").body(),
                root.get("/admin/students?number=s2").body(),
                root.get("/admin/students?number=%22%3E" + IMAGE).body(),
                root.post(enrolPath(), "studentNumber=" + IMAGE).body());

        for (String page : pages) {
            assertTrue(page.contains("&lt;img"), page);
            assertFalse(page.contains("<img"), page);
        }
    }

    @Test
    void enrollingByNumberNeedsTheFormToken() throws Exception {
        assertEquals(403, signedIn("root").postRaw(enrolPath(), "studentNumber=s2").statusCode());

        assertEquals(1, t.activeRows(section));
    }

    @Test
    void aStudentWhoSendsAnotherNumberEnrolsOnlyThemselves() throws Exception {
        assertEquals(303, signedIn("bob").post(enrolPath(), "studentNumber=s1").statusCode());
        assertEquals(303, signedIn("ann").post("/sections/" + otherSection + "/enrol", "studentNumber=s2")
                .statusCode());

        for (long student : new long[] {ann, bob}) {
            assertEquals(2, t.number("SELECT COUNT(*) FROM enrolment WHERE student_id = ? AND status = 'ENROLLED'",
                    student));
        }
    }

    @Test
    void malformedInputIsNeverAServerError() throws Exception {
        Browser root = signedIn("root");
        List<Executable> all = new ArrayList<>();
        for (String path : new String[] {"/admin/audit?page=-9", "/admin/audit?page=2147483647",
            "/admin/import?imported=x", "/admin/students?number=", "/admin/students?number=%00",
            "/admin/students?number=%FF", "/admin/students?number=" + "9".repeat(5000)}) {
            all.add(answeredBelow500(path, root.get(path)));
        }
        for (String number : new String[] {"%zz", "%00", "%F0%9F%98%80", "x".repeat(5000), "x".repeat(2_000_000)}) {
            all.add(answeredBelow500(number, root.post(enrolPath(), "studentNumber=" + number)));
        }
        for (String form : new String[] {"username=" + "u".repeat(5000) + "&password=x",
            "username=%00&password=%00", "username=ann"}) {
            HttpResponse<String> response = anonymous().post("/login", form);
            all.add(() -> assertEquals(401, response.statusCode(), shorten(form)));
        }
        assertAll(all);
        assertEquals(1, t.activeRows(section));
    }

    private static Executable answeredBelow500(String input, HttpResponse<String> response) {
        return () -> assertTrue(response.statusCode() < 500, shorten(input) + " -> " + response.statusCode());
    }

    private static String shorten(String input) {
        return input.substring(0, Math.min(50, input.length()));
    }

    @Test
    void parallelRequestsForOneNumberTakeOneSeatAndOneAuditRow() throws Exception {
        Browser root = signedIn("root");
        String form = "studentNumber=s2&csrf=" + root.token();
        Callable<Integer> request = () -> root.postRaw(enrolPath(), form).statusCode();
        try (ExecutorService pool = Executors.newFixedThreadPool(16)) {
            for (Future<Integer> status : pool.invokeAll(Collections.nCopies(16, request))) {
                assertEquals(303, status.get());
            }
        }

        assertEquals(2, t.seatsTaken(section));
        assertEquals(2, t.activeRows(section));
        assertEquals(1, auditRows("ENROL", "OK"));
    }
}
