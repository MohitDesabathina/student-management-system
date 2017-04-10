package sms.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static sms.TestDb.as;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import sms.FaultyDataSource;
import sms.TestDb;
import sms.db.Tx;
import sms.db.DatabaseException;
import sms.domain.Actor;
import sms.domain.Refusal;
import sms.domain.Role;

class CsvImportTest {
    private static final String HEADER = "student_number,full_name,email\n";

    private final Actor admin = new Actor(1000, Role.ADMIN, null);
    private TestDb t;
    private ImportService imports;

    protected TestDb.Engine engine() {
        return TestDb.Engine.H2;
    }

    @BeforeEach
    void setUp() {
        t = TestDb.create(engine());
        imports = new ImportService(t.db.tx());
    }

    @AfterEach
    void tearDown() {
        t.close();
    }

    private ImportService.Result run(String csv) {
        return imports.importStudents(admin, csv.getBytes(StandardCharsets.UTF_8));
    }

    private long students() {
        return t.number("SELECT COUNT(*) FROM student");
    }

    private static List<String> described(ImportService.Result result) {
        return result.errors().stream().map(e -> e.line() + " " + e.column() + ": " + e.reason()).toList();
    }

    private static String rows(int count) {
        StringBuilder csv = new StringBuilder(HEADER);
        for (int i = 0; i < count; i++) {
            csv.append('n').append(i).append(",Person ").append(i).append(",n").append(i).append("@example.test\n");
        }
        return csv.toString();
    }

    @Test
    void studentsSavedByOthersWhileTheCheckRunsAreAllReported() {
        // Far apart in the file, so that lookups made in separate batches would see them differently.
        Runnable otherImport = () -> {
            for (int i : new int[] {0, 1199}) {
                t.update("INSERT INTO student (student_number, full_name, email) VALUES (?, 'Elsewhere', ?)",
                        "n" + i, "n" + i + "@example.test");
            }
        };
        ImportService racing = new ImportService(new Tx(
                FaultyDataSource.afterFirstQuery(t.db.dataSource(), "FROM student", otherImport), t.db.dialect()));

        ImportService.Result result = racing.importStudents(admin, rows(1200).getBytes(StandardCharsets.UTF_8));

        assertEquals(List.of("2 student_number: already exists", "2 email: already exists",
                "1201 student_number: already exists", "1201 email: already exists"), described(result));
        assertEquals(2, students());
    }

    @Test
    void theValidSampleImportsEveryRowOnceWithOneAuditRow() throws IOException {
        byte[] sample = Files.readAllBytes(Path.of("samples", "students-valid.csv"));

        ImportService.Result result = imports.importStudents(admin, sample);

        assertEquals(List.of(), described(result));
        assertEquals(3, result.imported());
        assertEquals(3, students());
        assertEquals(1, t.number("SELECT COUNT(*) FROM student WHERE full_name = 'Okafor, Chidi'"));
        assertEquals(1, t.number("SELECT COUNT(*) FROM student WHERE full_name = 'Zoë Meyer'"));
        assertEquals(1, t.number("SELECT COUNT(*) FROM audit_log WHERE action = 'IMPORT' AND outcome = 'OK'"));
    }

    @Test
    void aByteOrderMarkAndWindowsLineEndsAreAccepted() {
        assertEquals(1, run("\uFEFFstudent_number,full_name,email\r\nb1,Bom,b1@example.test\r\n").imported());
    }

    @Test
    void everyBadRowIsReportedWithLineColumnAndReasonAndNothingIsSaved() throws IOException {
        byte[] sample = Files.readAllBytes(Path.of("samples", "students-with-errors.csv"));

        ImportService.Result result = imports.importStudents(admin, sample);

        assertEquals(List.of(
                "3 student_number: is required",
                "4 full_name: is required",
                "5 email: is not an email address",
                "6 student_number: repeats line 2",
                "7 email: repeats line 2",
                "8 row: needs 3 values, found 2"), described(result));
        assertEquals(0, result.imported());
        assertEquals(0, students());
    }

    @Test
    void duplicatesAgainstTheDatabaseIgnoreCase() {
        t.update("INSERT INTO student (student_number, full_name, email) VALUES ('AB1', 'Old', 'old@example.test')");

        ImportService.Result result = run(HEADER + "ab1,New,new@example.test\nx2,New,OLD@example.test\n");

        assertEquals(List.of("2 student_number: already exists", "3 email: already exists"), described(result));
        assertEquals(1, students());
    }

    @Test
    void overlongAndUnusableValuesAreReported() {
        ImportService.Result result = run(HEADER + "n".repeat(21) + "," + "x".repeat(201) + ",a@example.test\n"
                + "né,Name,é@example.test\n");

        assertEquals(List.of(
                "2 student_number: may have at most 20 letters, digits, dots, dashes or underscores",
                "2 full_name: is longer than 200 characters",
                "3 student_number: may have at most 20 letters, digits, dots, dashes or underscores",
                "3 email: is not an email address"), described(result));
    }

    @Test
    void lineNumbersFollowValuesThatSpanLines() {
        assertEquals(List.of("2 full_name: contains a control character", "4 email: is required"),
                described(run(HEADER + "m1,\"Two\nLines\",m1@example.test\nm2,Name,\n")));
    }

    @Test
    void aBadFileIsReportedAsAWholeAndNothingIsSaved() {
        assertEquals(List.of("1 header: must be student_number,full_name,email"),
                described(run("id,name,email\n1,a,a@example.test\n")));
        assertEquals(List.of("1 header: must be student_number,full_name,email"), described(run("")));
        assertEquals(List.of("2 file: has no rows"), described(run(HEADER)));
        assertEquals(List.of("1 file: is not UTF-8 text"),
                described(imports.importStudents(admin, new byte[] {(byte) 0xff, (byte) 0xfe, 'a'})));
        assertEquals(List.of("3 file: is not valid CSV; this line and the rows after it were not checked"),
                described(run(HEADER + "q1,Fine,q1@example.test\nq2,\"never closed,q2@example.test\n")));
        assertEquals(0, students());
    }

    @Test
    void moreThanFiveThousandRowsOrOneMegabyteIsTooLarge() {
        assertEquals(5000, run(rows(5000)).imported());
        t.update("DELETE FROM student");

        assertEquals(Refusal.Code.TOO_LARGE, assertThrows(Refusal.class, () -> run(rows(5001))).code());
        assertEquals(Refusal.Code.TOO_LARGE, assertThrows(Refusal.class,
                () -> imports.importStudents(admin, new byte[ImportService.MAX_BYTES + 1])).code());
        assertEquals(0, students());
    }

    @Test
    void onlyAnAdminImports() {
        long student = t.student();

        assertEquals(Refusal.Code.FORBIDDEN, assertThrows(Refusal.class,
                () -> imports.importStudents(as(student), HEADER.getBytes(StandardCharsets.UTF_8))).code());
    }

    @Test
    void whenTheAuditRowCannotBeWrittenNothingIsImported() {
        t.update("DROP TABLE audit_log");

        assertThrows(DatabaseException.class, () -> run(rows(3)));

        assertEquals(0, students());
    }

    /** Both pass validation at once; the loser must still get row errors, not a server error. */
    @Test
    void twoImportsOfTheSameFileAtOnceSaveItOnce() throws Exception {
        String csv = rows(200);
        for (int round = 0; round < 10; round++) {
            t.update("DELETE FROM student");
            CyclicBarrier start = new CyclicBarrier(2);
            try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
                List<Future<ImportService.Result>> both = pool.invokeAll(java.util.Collections.nCopies(2, () -> {
                    start.await(30, TimeUnit.SECONDS);
                    return run(csv);
                }));

                int first = both.get(0).get().imported();
                int second = both.get(1).get().imported();

                assertEquals(200, first + second, "round " + round);
                assertEquals(200, students());
                assertEquals(400, both.get(0).get().errors().size() + both.get(1).get().errors().size());
            }
        }
    }

    @Test
    void oldMacLineEndsAndBlankLinesKeepTheLineNumbersRight() {
        assertEquals(List.of("3 full_name: is required"),
                described(run("student_number,full_name,email\rr1,One,r1@example.test\rr2,,r2@example.test\r")));
        assertEquals(List.of("4 full_name: is required"),
                described(run(HEADER + "\n  \nr3,,r3@example.test\n\n")));
        assertEquals(1, run(HEADER + "r4,No Final Newline,r4@example.test").imported());
    }

    @Test
    void aRowOfCommasAndAnExtraColumnAreRowErrors() {
        assertEquals(List.of("2 student_number: is required", "2 full_name: is required", "2 email: is required",
                "3 row: needs 3 values, found 4"), described(run(HEADER + ",,\nc1,Name,c1@example.test,\n")));
    }

    @Test
    void exactlyOneMegabyteIsRead() {
        String row = "e1,Edge,e1@example.test\n";
        String padded = HEADER + row + " ".repeat(ImportService.MAX_BYTES - HEADER.length() - row.length());

        assertEquals(1, run(padded).imported());
    }

    /** SQL in a value is data. */
    @Test
    void quotesAndSqlInANameAreStoredAsTyped() {
        assertEquals(1, run(HEADER + "i1,\"Robert'); DROP TABLE student;--\",i1@example.test\n").imported());

        assertEquals(1, t.number("SELECT COUNT(*) FROM student WHERE full_name = ?",
                "Robert'); DROP TABLE student;--"));
    }

    /** The database itself refuses a second spelling, so no path can store both. */
    @Test
    void numbersAndEmailAddressesAreUniqueWhateverTheirCase() {
        String insert = "INSERT INTO student (student_number, full_name, email) VALUES (?, 'N', ?)";
        t.update(insert, "AB1", "one@example.test");

        assertThrows(IllegalStateException.class, () -> t.update(insert, "ab1", "two@example.test"));
        assertThrows(IllegalStateException.class, () -> t.update(insert, "cd2", "ONE@example.test"));
        assertEquals(1, students());
    }

    @Test
    void twoImportsThatDifferOnlyInLetterCaseSaveEachStudentOnce() throws Exception {
        String lower = rows(200);
        String upper = HEADER + lower.substring(HEADER.length()).toUpperCase(java.util.Locale.ROOT);
        for (int round = 0; round < 10; round++) {
            t.update("DELETE FROM student");
            CyclicBarrier start = new CyclicBarrier(2);
            try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
                List<Future<ImportService.Result>> both = pool.invokeAll(List.of(lower, upper).stream()
                        .<java.util.concurrent.Callable<ImportService.Result>>map(csv -> () -> {
                            start.await(30, TimeUnit.SECONDS);
                            return run(csv);
                        }).toList());

                assertEquals(200, both.get(0).get().imported() + both.get(1).get().imported(), "round " + round);
                assertEquals(200, students(), "round " + round);
            }
        }
    }

    /** The parser cannot find the next row after a broken quote, so the report says where checking stopped. */
    @Test
    void aMalformedQuoteSaysThatLaterRowsWereNotChecked() {
        assertEquals(List.of("2 full_name: is required",
                        "3 file: is not valid CSV; this line and the rows after it were not checked"),
                described(run(HEADER + "q1,,q1@example.test\nq2,\"bad\"quote,q2@example.test\nq3,,nope\n")));
        assertEquals(0, students());
    }

    @Test
    void namesWithoutALetterOrWithControlCharactersAreRejected() {
        String[] names = {"\u00A0\u00A0", "\u200B", "\u00A0\u200B\uFEFF", "\u3164", "123", "A\u0000B", "A\u0007B",
            "A\u0085B", "A\tB"};
        StringBuilder csv = new StringBuilder(HEADER);
        for (int i = 0; i < names.length; i++) {
            csv.append('k').append(i).append(",\"").append(names[i]).append("\",k").append(i).append("@example.test\n");
        }

        ImportService.Result result = run(csv.toString());

        assertEquals(List.of("2 full_name: has no letters", "3 full_name: has no letters",
                "4 full_name: has no letters", "5 full_name: has no letters", "6 full_name: has no letters",
                "7 full_name: contains a control character", "8 full_name: contains a control character",
                "9 full_name: contains a control character", "10 full_name: contains a control character"),
                described(result));
        assertEquals(0, students());
    }

    @Test
    void namesInOtherScriptsAreAccepted() {
        assertEquals(3, run(HEADER + "u1,\u5F20\u4F1F,u1@example.test\nu2,\u0410\u043D\u043D\u0430,u2@example.test\n"
                + "u3,O'Brien-N\u00FA\u00F1ez 3rd,u3@example.test\n").imported());
    }
}
