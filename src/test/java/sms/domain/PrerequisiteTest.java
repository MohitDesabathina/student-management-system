package sms.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PrerequisiteTest {
    private final List<Prerequisites.Requirement> required = List.of(
            new Prerequisites.Requirement(1, "CS101", new BigDecimal("2.0")),
            new Prerequisites.Requirement(2, "MA101", new BigDecimal("2.7")));

    @ParameterizedTest
    @CsvSource({"A,4.0", "A-,3.7", "B+,3.3", "B,3.0", "B-,2.7", "C+,2.3", "C,2.0", "C-,1.7", "D,1.0", "F,0"})
    void gradePointsFollowTheScale(String letter, BigDecimal points) {
        assertEquals(0, points.compareTo(Grade.of(letter).points()));
    }

    @Test
    void nothingGradedNamesEveryMissingCourse() {
        assertEquals(List.of("CS101", "MA101"), Prerequisites.missing(required, List.of()));
    }

    @Test
    void theMinimumGradeItselfPassesAndOneStepBelowDoesNot() {
        assertEquals(List.of("MA101"), Prerequisites.missing(required, List.of(
                new Prerequisites.Attempt(1, Grade.C), new Prerequisites.Attempt(2, Grade.C_PLUS))));
    }

    @Test
    void anyOneGoodEnoughAttemptCounts() {
        assertEquals(List.of(), Prerequisites.missing(required, List.of(
                new Prerequisites.Attempt(1, Grade.F), new Prerequisites.Attempt(1, Grade.B),
                new Prerequisites.Attempt(2, Grade.B_MINUS), new Prerequisites.Attempt(2, Grade.D))));
    }
}
