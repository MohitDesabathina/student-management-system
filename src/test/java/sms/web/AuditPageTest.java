package sms.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import sms.Browser;

class AuditPageTest extends WebFixture {
    @Test
    void newestFirstFiftyToAPage() throws Exception {
        for (int i = 1; i <= 60; i++) {
            t.update("INSERT INTO audit_log (at_utc, actor_id, action, entity, entity_id, outcome, detail)"
                    + " VALUES ('2017-01-09 10:00:00', NULL, 'TEST', 'x', ?, 'OK', ?)", i, "entry-" + i + ";");
        }
        Browser root = signedIn("root");

        String first = root.get("/admin/audit").body();
        String second = root.get("/admin/audit?page=2").body();

        assertTrue(first.indexOf("entry-60;") >= 0 && first.indexOf("entry-60;") < first.indexOf("entry-11;"));
        assertFalse(first.contains("entry-10;"), "the 51st row belongs to page 2");
        assertTrue(first.contains("/admin/audit?page=2"));
        assertTrue(second.contains("entry-10;"));
        assertFalse(second.contains("entry-11;"));
        assertFalse(second.contains("/admin/audit?page=3"));
        assertEquals(422, root.get("/admin/audit?page=abc").statusCode());
        assertEquals(200, root.get("/admin/audit?page=-4").statusCode());
    }

    @Test
    void showsWhoDidItAndEscapesWhatTheyTyped() throws Exception {
        Browser root = signedIn("root");
        root.post("/sections/" + section + "/enrol", "studentNumber=%3Cscript%3E");

        String page = root.get("/admin/audit").body();

        assertTrue(page.matches("(?s).*<td>\\s*root\\s*</td>.*"), page);
        assertTrue(page.contains("student=&lt;script&gt;"), page);
        assertFalse(page.contains("<script>"), page);
    }
}
