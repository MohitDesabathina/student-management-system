package sms.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PasswordHasherTest {
    private final PasswordHasher hasher = new PasswordHasher(1_000);

    @Test
    void storedHashIsSaltedRecordsIterationsAndVerifies() {
        String stored = hasher.hash("correct horse");

        assertTrue(stored.startsWith("pbkdf2-sha256$1000$"), stored);
        assertNotEquals(stored, hasher.hash("correct horse"), "salt must differ");
        assertTrue(new PasswordHasher(5_000).matches("correct horse", stored), "stored iterations are used");
        assertFalse(hasher.matches("wrong horse", stored));
    }
}
