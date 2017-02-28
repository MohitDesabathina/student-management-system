package sms.repo;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

public final class StudentRepo {
    public record Listed(long id, String number, String fullName) {
    }

    public record New(String number, String fullName, String email) {
    }

    private static final int KEYS_PER_LIST = 500;

    private StudentRepo() {
    }

    /** Locks the student row, which serialises every change for one student. */
    public static Optional<Listed> lock(Connection c, long id) throws SQLException {
        return Sql.one(c, r -> new Listed(r.getLong(1), r.getString(2), r.getString(3)),
                "SELECT id, student_number, full_name FROM student WHERE id = ? FOR UPDATE", id);
    }

    public static Optional<Listed> find(Connection c, long id) throws SQLException {
        return Sql.one(c, r -> new Listed(r.getLong(1), r.getString(2), r.getString(3)),
                "SELECT id, student_number, full_name FROM student WHERE id = ?", id);
    }

    /** Ignores letter case and nothing else, the same on both engines (see {@link UserRepo#find}). */
    public static Optional<Listed> findByNumber(Connection c, String number) throws SQLException {
        record Stored(String key, Listed student) {
        }
        String key = number.toLowerCase(Locale.ROOT);
        return Sql.one(c, r -> new Stored(r.getString(1), new Listed(r.getLong(2), r.getString(3), r.getString(4))),
                        "SELECT student_number_key, id, student_number, full_name FROM student"
                                + " WHERE student_number_key = ?", key)
                .filter(stored -> stored.key().equals(key))
                .map(Stored::student);
    }

    /** Lower-case keys that are already stored. */
    public record Taken(Set<String> numbers, Set<String> emails) {
    }

    /**
     * Which of these lower-case keys are stored, read through the unique key indexes in IN lists of at most
     * {@value #KEYS_PER_LIST}. The lists are parts of one statement, so it is one view of the table: a commit
     * by someone else is seen for every key or for none.
     */
    public static Taken taken(Connection c, List<String> numberKeys, List<String> emailKeys) throws SQLException {
        Taken taken = new Taken(new HashSet<>(), new HashSet<>());
        List<String> parts = new ArrayList<>();
        List<Object> keys = new ArrayList<>();
        addLists(parts, keys, "SELECT 1, student_number_key FROM student WHERE student_number_key", numberKeys);
        addLists(parts, keys, "SELECT 2, email_key FROM student WHERE email_key", emailKeys);
        if (!parts.isEmpty()) {
            Sql.list(c, r -> (r.getInt(1) == 1 ? taken.numbers() : taken.emails()).add(r.getString(2)),
                    String.join(" UNION ALL ", parts), keys.toArray());
        }
        return taken;
    }

    private static void addLists(List<String> parts, List<Object> keys, String select, List<String> wanted) {
        for (int from = 0; from < wanted.size(); from += KEYS_PER_LIST) {
            List<String> list = wanted.subList(from, Math.min(from + KEYS_PER_LIST, wanted.size()));
            parts.add(select + " IN (?" + ", ?".repeat(list.size() - 1) + ")");
            keys.addAll(list);
        }
    }

    public static void insert(Connection c, List<New> students) throws SQLException {
        Sql.batch(c, "INSERT INTO student (student_number, full_name, email) VALUES (?, ?, ?)",
                students.stream().map(s -> new Object[] {s.number(), s.fullName(), s.email()}).toList());
    }
}
