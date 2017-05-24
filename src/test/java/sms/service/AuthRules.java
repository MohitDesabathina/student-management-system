package sms.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import sms.TestDb;
import sms.domain.Role;

/** Sign-in names, run on H2 and, when available, on MySQL, which must answer alike. */
public abstract class AuthRules {
    private final PasswordHasher hasher = new PasswordHasher(10);
    private TestDb t;
    private AuthService auth;

    protected abstract TestDb.Engine engine();

    @BeforeEach
    void setUp() {
        t = TestDb.create(engine());
        t.user("admin", hasher.hash("pw"), Role.ADMIN, null);
        auth = new AuthService(t.db.tx(), hasher);
    }

    @AfterEach
    void tearDown() {
        t.close();
    }

    @Test
    void theUsernameIgnoresLetterCaseAndNothingElse() {
        for (String same : List.of("admin", "ADMIN", "Admin")) {
            assertEquals(true, auth.authenticate(same, "pw").isPresent(), same);
        }
        for (String other : List.of("\u00E1dmin", "admin ", "ad\u200Bmin", "ad\u0000min", "admın")) {
            assertEquals(false, auth.authenticate(other, "pw").isPresent(), other);
        }
        assertEquals(false, auth.authenticate("ADMIN", "PW").isPresent(), "the password keeps its case");
    }

    /** People type passwords into the username box, and an administrator reads the log. */
    @Test
    void aFailedSignInRecordsTheUsernameOnlyWhenItNamesAnAccount() {
        auth.authenticate("Admin", "wrong");
        auth.authenticate("correct horse battery", "wrong");

        assertEquals(List.of("username=Admin", "no such account"),
                t.strings("SELECT detail FROM audit_log WHERE action = 'LOGIN' ORDER BY id"));
    }

    @Test
    void twoSpellingsOfOneUsernameCannotBothExist() {
        assertThrows(IllegalStateException.class, () -> t.user("Admin", "x", Role.ADMIN, null));
    }
}
