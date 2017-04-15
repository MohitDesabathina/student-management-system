package sms.service;

import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import sms.domain.Refusal;
import sms.repo.StudentRepo;

/**
 * Reads an uploaded student file and reports every problem that needs no database. Student numbers and
 * email addresses are ASCII and compared without case, so both engines agree on what is a duplicate.
 */
final class StudentCsv {
    static final int MAX_ROWS = 5000;
    private static final List<String> HEADER = List.of("student_number", "full_name", "email");
    private static final int NAME_LIMIT = 200;
    private static final Pattern NUMBER = Pattern.compile("[A-Za-z0-9._-]{1,20}");
    private static final Pattern EMAIL =
            Pattern.compile("[A-Za-z0-9._%+-]{1,64}@[A-Za-z0-9.-]{1,130}\\.[A-Za-z]{2,}");

    /** A row with the line it starts on, for errors found later. */
    record Row(long line, StudentRepo.New student) {
    }

    record Parsed(List<Row> rows, List<ImportService.RowError> errors) {
    }

    private final List<Row> rows = new ArrayList<>();
    private final List<ImportService.RowError> errors = new ArrayList<>();
    private final Map<String, Long> numbers = new HashMap<>();
    private final Map<String, Long> emails = new HashMap<>();

    private StudentCsv() {
    }

    static Parsed parse(byte[] file) {
        if (file.length > ImportService.MAX_BYTES) {
            throw new Refusal(Refusal.Code.TOO_LARGE, "The file is larger than 1 MB.");
        }
        StudentCsv csv = new StudentCsv();
        csv.read(file);
        return new Parsed(csv.rows, csv.errors);
    }

    private void read(byte[] file) {
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(file))
                    .toString();
        } catch (CharacterCodingException e) {
            error(1, "file", "is not UTF-8 text");
            return;
        }
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1);
        }
        // The line on which the next record starts; a quoted value may span several.
        long line = 1;
        try (CSVParser parser = CSVFormat.RFC4180.builder().setIgnoreEmptyLines(false).get()
                .parse(new StringReader(text))) {
            Iterator<CSVRecord> records = parser.iterator();
            if (!records.hasNext() || !records.next().stream().map(String::strip).toList().equals(HEADER)) {
                error(1, "header", "must be " + String.join(",", HEADER));
                return;
            }
            int count = 0;
            line = parser.getCurrentLineNumber() + 1;
            while (records.hasNext()) {
                CSVRecord record = records.next();
                // A blank line carries no student.
                if (record.size() > 1 || !record.get(0).isBlank()) {
                    if (++count > MAX_ROWS) {
                        throw new Refusal(Refusal.Code.TOO_LARGE,
                                "The file has more than " + MAX_ROWS + " rows.");
                    }
                    row(line, record);
                }
                line = parser.getCurrentLineNumber() + 1;
            }
            if (count == 0) {
                error(2, "file", "has no rows");
            }
        } catch (UncheckedIOException | IOException e) {
            // The parser cannot say where the next row begins, so nothing after this point is guessed at.
            error(line, "file", "is not valid CSV; this line and the rows after it were not checked");
        }
    }

    private void row(long line, CSVRecord record) {
        if (record.size() != HEADER.size()) {
            error(line, "row", "needs " + HEADER.size() + " values, found " + record.size());
            return;
        }
        String number = record.get(0).strip();
        String name = record.get(1).strip();
        String email = record.get(2).strip();
        if (required(line, "student_number", number)) {
            if (!NUMBER.matcher(number).matches()) {
                error(line, "student_number", "may have at most 20 letters, digits, dots, dashes or underscores");
            } else {
                unique(line, "student_number", number, numbers);
            }
        }
        if (required(line, "full_name", name)) {
            checkName(line, name);
        }
        if (required(line, "email", email)) {
            if (!EMAIL.matcher(email).matches()) {
                error(line, "email", "is not an email address");
            } else {
                unique(line, "email", email, emails);
            }
        }
        rows.add(new Row(line, new StudentRepo.New(number, name, email)));
    }

    private void checkName(long line, String name) {
        if (name.codePoints().anyMatch(Character::isISOControl)) {
            error(line, "full_name", "contains a control character");
        } else if (name.codePoints().noneMatch(StudentCsv::isVisibleLetter)) {
            error(line, "full_name", "has no letters");
        } else if (name.length() > NAME_LIMIT) {
            error(line, "full_name", "is longer than " + NAME_LIMIT + " characters");
        }
    }

    /** The Hangul fillers count as letters in Unicode but show nothing. */
    private static boolean isVisibleLetter(int c) {
        return Character.isLetter(c) && c != 0x115F && c != 0x1160 && c != 0x3164 && c != 0xFFA0;
    }

    private boolean required(long line, String column, String value) {
        if (value.isEmpty()) {
            error(line, column, "is required");
        }
        return !value.isEmpty();
    }

    private void unique(long line, String column, String value, Map<String, Long> seen) {
        Long first = seen.putIfAbsent(value.toLowerCase(Locale.ROOT), line);
        if (first != null) {
            error(line, column, "repeats line " + first);
        }
    }

    private void error(long line, String column, String reason) {
        errors.add(new ImportService.RowError(line, column, reason));
    }
}
