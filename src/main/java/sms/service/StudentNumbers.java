package sms.service;

import java.sql.Connection;
import java.sql.SQLException;
import sms.domain.Refusal;
import sms.repo.StudentRepo;

/** Turns a student number someone typed into the student, or a refusal that says why not. */
final class StudentNumbers {
    static final int MAX_LENGTH = 20;

    private StudentNumbers() {
    }

    static StudentRepo.Listed require(Connection c, String typed) throws SQLException {
        String number = typed.strip();
        if (number.isEmpty() || number.length() > MAX_LENGTH) {
            throw new Refusal(Refusal.Code.INVALID,
                    "Enter a student number of at most " + MAX_LENGTH + " characters.");
        }
        return StudentRepo.findByNumber(c, number).orElseThrow(
                () -> new Refusal(Refusal.Code.NOT_FOUND, "No student has the number " + number + "."));
    }
}
