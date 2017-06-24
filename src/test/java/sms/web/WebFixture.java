package sms.web;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.javalin.Javalin;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import sms.Browser;
import sms.TestDb;
import sms.domain.Role;
import sms.service.PasswordHasher;

/**
 * ann and bob are students, ivy teaches {@code section}, ian teaches {@code otherSection}, root is the
 * administrator. ann and bob are each enrolled in one section.
 */
abstract class WebFixture {
    final PasswordHasher hasher = new PasswordHasher(10);
    final List<Routes.Declared> declared = new ArrayList<>();
    TestDb t;
    Javalin app;
    long ann;
    long bob;
    long section;
    long otherSection;
    long annsEnrolment;
    long bobsEnrolment;

    @BeforeEach
    void startApp() {
        t = TestDb.create(TestDb.Engine.H2);
        ann = t.student();
        bob = t.student();
        t.user("ann", hasher.hash("pw-ann"), Role.STUDENT, ann);
        t.user("bob", hasher.hash("pw-bob"), Role.STUDENT, bob);
        long ivy = t.user("ivy", hasher.hash("pw-ivy"), Role.INSTRUCTOR, null);
        long ian = t.user("ian", hasher.hash("pw-ian"), Role.INSTRUCTOR, null);
        t.user("root", hasher.hash("pw-root"), Role.ADMIN, null);
        section = t.openSection(5);
        otherSection = t.openSection(5);
        t.update("UPDATE section SET instructor_id = ? WHERE id = ?", ivy, section);
        t.update("UPDATE section SET instructor_id = ? WHERE id = ?", ian, otherSection);
        annsEnrolment = enrolment(ann, section);
        bobsEnrolment = enrolment(bob, otherSection);
        app = WebApp.start(t.db, hasher, 0, declared);
    }

    @AfterEach
    void stopApp() {
        app.stop();
        t.close();
    }

    private long enrolment(long student, long target) {
        t.update("UPDATE section SET seats_taken = seats_taken + 1 WHERE id = ?", target);
        return t.insert("INSERT INTO enrolment (student_id, section_id, status) VALUES (?, ?, 'ENROLLED')",
                student, target);
    }

    Browser anonymous() {
        return new Browser(app.port());
    }

    Browser signedIn(String user) throws Exception {
        Browser browser = anonymous();
        assertEquals(303, browser.signIn(user, "pw-" + user).statusCode());
        return browser;
    }

    long auditRows(String action, String outcome) {
        return t.number("SELECT COUNT(*) FROM audit_log WHERE action = ? AND outcome = ?", action, outcome);
    }
}
