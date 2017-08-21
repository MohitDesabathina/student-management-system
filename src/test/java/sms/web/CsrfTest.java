package sms.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;
import sms.Browser;

class CsrfTest extends WebFixture {
    @Test
    void aPostWithoutTheSessionTokenChangesNothingAndIsLogged() throws Exception {
        Browser ann = signedIn("ann");
        String path = "/enrolments/" + annsEnrolment + "/drop";
        String someoneElses = anonymous().token();

        assertEquals(403, ann.postRaw(path, "").statusCode());
        assertEquals(403, ann.postRaw(path, "csrf=" + someoneElses).statusCode());

        assertEquals(1, t.seatsTaken(section));
        assertEquals(2, auditRows("CSRF", "REFUSED"));
        assertEquals(303, ann.post(path, "").statusCode());
    }

    @Test
    void signingInNeedsTheTokenToo() throws Exception {
        Browser browser = anonymous();

        assertEquals(403, browser.postRaw("/login", "username=ann&password=pw-ann").statusCode());
        assertEquals("/login", browser.get("/sections").headers().firstValue("location").orElse(""));
    }

    @Test
    void theTokenChangesWhenSomeoneSignsIn() throws Exception {
        Browser browser = anonymous();
        String before = browser.token();

        browser.signIn("ann", "pw-ann");

        assertNotEquals(before, browser.token());
    }
}
