package sms.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import sms.Browser;
import sms.service.ImportService;

class ImportPageTest extends WebFixture {
    private static final String HEADER = "student_number,full_name,email\n";

    private long students() {
        return t.number("SELECT COUNT(*) FROM student");
    }

    @Test
    void anUploadRedirectsAndSaysOnceHowManyRowsWereImported() throws Exception {
        Browser root = signedIn("root");
        assertTrue(root.get("/admin/import").body().contains("multipart/form-data"));

        HttpResponse<String> response = root.upload("/admin/import", HEADER + "w1,Web,w1@example.test\n");

        assertEquals(303, response.statusCode(), response.body());
        String location = response.headers().firstValue("location").orElse("");
        assertEquals("/admin/import", location);
        assertTrue(root.get(location).body().contains("Imported 1 student."));
        assertFalse(root.get(location).body().contains("Imported"), "shown once");
        assertFalse(root.get("/admin/import?imported=999").body().contains("Imported"),
                "nothing is taken from the address");
        assertEquals(3, students());
    }

    @Test
    void rowErrorsAreShownAsATableWith422() throws Exception {
        HttpResponse<String> response = signedIn("root").upload("/admin/import", HEADER + "w1,<b>,nope\n");

        assertEquals(422, response.statusCode());
        assertTrue(response.body().contains("<td>2</td>"), response.body());
        assertTrue(response.body().contains("is not an email address"));
        assertEquals(2, students());
    }

    @Test
    void aMissingFileIs422() throws Exception {
        assertEquals(422, signedIn("root").post("/admin/import", "").statusCode());
    }

    @Test
    void anOversizedUploadIs413WhetherOrNotItDeclaresItsLength() throws Exception {
        Browser root = signedIn("root");
        String justOver = HEADER + "x".repeat(ImportService.MAX_BYTES);
        String farOver = HEADER + "x".repeat(2 * ImportService.MAX_BYTES);

        assertEquals(413, root.upload("/admin/import", justOver).statusCode());
        assertEquals(413, root.upload("/admin/import", farOver).statusCode());
        assertEquals(413, root.upload("/admin/import", farOver, HttpRequest.BodyPublishers::ofByteArray, true)
                .statusCode());
        assertEquals(2, students());
    }

    /** A body cut short is not one that is too large; the two come out of the server the same way. */
    @Test
    void anUploadThatCannotBeReadIsA400NotA413() throws Exception {
        HttpResponse<String> response = signedIn("root").upload("/admin/import", HEADER,
                bytes -> HttpRequest.BodyPublishers.ofByteArray(Arrays.copyOf(bytes, bytes.length - 30)), false);

        assertEquals(400, response.statusCode(), response.body());
        assertTrue(response.body().contains("The upload could not be read."), response.body());
    }

    @Test
    void anUploadWithoutTheTokenIsRefused() throws Exception {
        assertEquals(403, signedIn("root").uploadRaw("/admin/import", "not-the-token",
                HEADER + "w1,Web,w1@example.test\n").statusCode());
        assertEquals(2, students());
    }
}
