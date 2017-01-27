package sms.domain;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class GpaTest {
    private static Gpa.Graded c(int credits, Grade grade) {
        return new Gpa.Graded(credits, grade);
    }

    private record Row(String expected, List<Gpa.Graded> courses) {
    }

    /** Each value worked out by hand: sum(points x credits) / sum(credits). */
    @Test
    void handComputedTable() {
        List<Row> table = List.of(
                new Row("n/a", List.of()),
                new Row("4.00", List.of(c(4, Grade.A))),
                new Row("0.00", List.of(c(3, Grade.F))),
                // (16 + 9) / 7 = 3.5714...
                new Row("3.57", List.of(c(4, Grade.A), c(3, Grade.B))),
                // (11.1 + 13.2) / 7 = 3.4714...
                new Row("3.47", List.of(c(3, Grade.A_MINUS), c(4, Grade.B_PLUS))),
                // A repeated course counts both attempts: (0 + 16) / 8.
                new Row("2.00", List.of(c(4, Grade.F), c(4, Grade.A))),
                // (49.5 + 8 + 9) / 20 = 3.325 exactly, so HALF_UP gives 3.33 and HALF_EVEN would not.
                new Row("3.33", List.of(c(15, Grade.B_PLUS), c(2, Grade.A), c(3, Grade.B))));

        assertAll(table.stream()
                .<Executable>map(row -> () -> assertEquals(row.expected(), Gpa.of(row.courses()), row.toString())));
    }
}
