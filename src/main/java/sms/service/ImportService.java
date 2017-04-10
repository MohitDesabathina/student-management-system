package sms.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import sms.db.DatabaseException;
import sms.db.Tx;
import sms.domain.Actor;
import sms.domain.Refusal;
import sms.domain.Role;
import sms.repo.AuditRepo;
import sms.repo.StudentRepo;

/** All-or-nothing import of students. Imported students get no sign-in. */
public final class ImportService {
    public static final int MAX_BYTES = 1 << 20;

    public record RowError(long line, String column, String reason) {
    }

    /** Either {@code imported} rows were saved, or nothing was and {@code errors} says why. */
    public record Result(int imported, List<RowError> errors) {
    }

    private final Tx tx;

    public ImportService(Tx tx) {
        this.tx = tx;
    }

    public Result importStudents(Actor actor, byte[] file) {
        if (actor.role() != Role.ADMIN) {
            throw new Refusal(Refusal.Code.FORBIDDEN, "Only an administrator imports students.");
        }
        StudentCsv.Parsed parsed = StudentCsv.parse(file);
        try {
            return tx.run(c -> save(c, actor, parsed));
        } catch (DatabaseException e) {
            if (!isConstraintViolation(e)) {
                throw e;
            }
            // Someone else saved one of these students after the check; checking again names the rows.
            return tx.run(c -> save(c, actor, parsed));
        }
    }

    private static Result save(Connection c, Actor actor, StudentCsv.Parsed parsed) throws SQLException {
        List<RowError> errors = new ArrayList<>(parsed.errors());
        StudentRepo.Taken taken = StudentRepo.taken(c,
                parsed.rows().stream().map(row -> key(row.student().number())).toList(),
                parsed.rows().stream().map(row -> key(row.student().email())).toList());
        for (StudentCsv.Row row : parsed.rows()) {
            if (taken.numbers().contains(key(row.student().number()))) {
                errors.add(new RowError(row.line(), "student_number", "already exists"));
            }
            if (taken.emails().contains(key(row.student().email()))) {
                errors.add(new RowError(row.line(), "email", "already exists"));
            }
        }
        if (!errors.isEmpty()) {
            errors.sort(Comparator.comparingLong(RowError::line));
            return new Result(0, errors);
        }
        StudentRepo.insert(c, parsed.rows().stream().map(StudentCsv.Row::student).toList());
        AuditRepo.insert(c, actor.userId(), "IMPORT", "student", null, "OK", "count=" + parsed.rows().size());
        return new Result(parsed.rows().size(), List.of());
    }

    private static String key(String value) {
        return value.toLowerCase(Locale.ROOT);
    }

    /** SQLSTATE class 23 is an integrity constraint violation on both engines. */
    private static boolean isConstraintViolation(DatabaseException e) {
        return e.getCause() instanceof SQLException sql && sql.getSQLState() != null
                && sql.getSQLState().startsWith("23");
    }
}
