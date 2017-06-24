package sms.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.javalin.Javalin;
import java.io.IOException;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import sms.Browser;
import sms.TestDb;
import sms.domain.Role;
import sms.service.PasswordHasher;

class WebTest {
    private final PasswordHasher hasher = new PasswordHasher(10);
    private TestDb t;
    private Javalin app;
    private long section;

    @BeforeEach
    void setUp() {
        t = TestDb.create(TestDb.Engine.H2);
        section = t.openSection(1);
        t.user("ann", hasher.hash("pw-ann"), Role.STUDENT, t.student());
        t.user("bob", hasher.hash("pw-bob"), Role.STUDENT, t.student());
        t.user("ivy", hasher.hash("pw-ivy"), Role.INSTRUCTOR, null);
        t.user("root", hasher.hash("pw-root"), Role.ADMIN, null);
        app = WebApp.start(t.db, hasher, 0);
    }

    @AfterEach
    void tearDown() {
        app.stop();
        t.close();
    }

    @Test
    void anonymousIsSentToLogin() throws Exception {
        HttpResponse<String> response = get(client(), "/sections");

        assertEquals(303, response.statusCode());
        assertEquals("/login", response.headers().firstValue("location").orElseThrow());
    }

    @Test
    void unknownUserAndWrongPasswordGetTheSameAnswer() throws Exception {
        HttpResponse<String> wrong = post(client(), "/login", "username=ann&password=nope");
        HttpResponse<String> unknown = post(client(), "/login", "username=zed&password=nope");

        assertEquals(401, wrong.statusCode());
        assertEquals(401, unknown.statusCode());
        assertEquals(withoutToken(wrong.body()), withoutToken(unknown.body()));
    }

    @Test
    void sessionCookieIsHttpOnlyAndSameSiteStrict() throws Exception {
        HttpResponse<String> response = post(client(), "/login", "username=ann&password=pw-ann");

        String cookie = String.join(";", response.headers().allValues("set-cookie"));
        assertTrue(cookie.contains("HttpOnly"), cookie);
        assertTrue(cookie.contains("SameSite=Strict"), cookie);
    }

    @Test
    void studentTakesTheLastSeatAndTheNextOneIsTold() throws Exception {
        Browser ann = signedIn("ann");
        Browser bob = signedIn("bob");
        assertTrue(get(ann, "/sections").body().contains("1 of 1"));

        HttpResponse<String> first = post(ann, "/sections/" + section + "/enrol", "");
        HttpResponse<String> second = post(bob, "/sections/" + section + "/enrol", "");

        assertEquals(303, first.statusCode());
        assertEquals(409, second.statusCode());
        assertTrue(second.body().contains("FULL"));
        assertTrue(get(ann, "/sections").body().contains("0 of 1"));
    }

    @Test
    void instructorMayNotEnrol() throws Exception {
        HttpResponse<String> response = post(signedIn("ivy"), "/sections/" + section + "/enrol", "");

        assertEquals(403, response.statusCode());
        assertEquals(0, t.activeRows(section));
    }

    @Test
    void aRouteWithoutRolesCannotBeRegistered() {
        assertThrows(IllegalArgumentException.class, () -> Routes.requireRoles("GET", "/oops"));
    }

    @Test
    void studentDropsThroughTheirOwnPageAndAnotherStudentCannot() throws Exception {
        Browser ann = signedIn("ann");
        post(ann, "/sections/" + section + "/enrol", "");
        long id = t.number("SELECT id FROM enrolment");
        assertTrue(get(ann, "/sections").body().contains("/enrolments/" + id + "/drop"));

        assertEquals(403, post(signedIn("bob"), "/enrolments/" + id + "/drop", "").statusCode());
        assertEquals(303, post(ann, "/enrolments/" + id + "/drop", "").statusCode());
        assertEquals(0, t.seatsTaken(section));
    }

    @Test
    void adminChangesCapacityAndBadInputIsExplained() throws Exception {
        Browser admin = signedIn("root");
        String path = "/sections/" + section + "/capacity";
        assertTrue(get(admin, "/sections").body().contains(path));

        assertEquals(422, post(admin, path, "capacity=many").statusCode());
        assertEquals(303, post(admin, path, "capacity=7").statusCode());
        assertEquals(7, t.number("SELECT capacity FROM section WHERE id = ?", section));
        assertEquals(403, post(signedIn("ann"), path, "capacity=9").statusCode());
    }

    @Test
    void failedLoginsAndForbiddenRequestsAreAudited() throws Exception {
        post(client(), "/login", "username=ann&password=nope");
        post(signedIn("ivy"), "/sections/" + section + "/enrol", "");

        assertEquals(1, t.number("SELECT COUNT(*) FROM audit_log WHERE action = 'LOGIN' AND outcome = 'REFUSED'"));
        assertEquals(1, t.number("SELECT COUNT(*) FROM audit_log WHERE action = 'ACCESS' AND outcome = 'REFUSED'"));
    }

    @Test
    void aBusyDatabaseAnswers503() throws Exception {
        Browser ann = signedIn("ann");
        try (var holder = t.db.dataSource().getConnection()) {
            sms.repo.SectionRepo.lock(holder, section);

            HttpResponse<String> response = post(ann, "/sections/" + section + "/enrol", "");

            assertEquals(503, response.statusCode());
            assertTrue(response.body().contains("BUSY"));
            holder.rollback();
        }
        assertEquals(0, t.activeRows(section));
    }

    private static String withoutToken(String body) {
        return body.replaceAll("name=\"csrf\" value=\"[^\"]+\"", "");
    }

    private Browser client() {
        return new Browser(app.port());
    }

    private Browser signedIn(String user) throws Exception {
        Browser client = client();
        assertEquals(303, client.signIn(user, "pw-" + user).statusCode());
        return client;
    }

    private static HttpResponse<String> get(Browser client, String path) throws IOException, InterruptedException {
        return client.get(path);
    }

    private static HttpResponse<String> post(Browser client, String path, String form)
            throws IOException, InterruptedException {
        return client.post(path, form);
    }
}
