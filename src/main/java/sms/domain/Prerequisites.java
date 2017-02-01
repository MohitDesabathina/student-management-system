package sms.domain;

import java.math.BigDecimal;
import java.util.List;

public final class Prerequisites {
    public record Requirement(long courseId, String code, BigDecimal minPoints) {
    }

    /** A graded enrolment. Courses still in progress are not attempts. */
    public record Attempt(long courseId, Grade grade) {
    }

    private Prerequisites() {
    }

    /** Codes of the required courses with no attempt at or above the minimum. */
    public static List<String> missing(List<Requirement> required, List<Attempt> graded) {
        return required.stream()
                .filter(r -> graded.stream().noneMatch(a -> a.courseId() == r.courseId()
                        && a.grade().points().compareTo(r.minPoints()) >= 0))
                .map(Requirement::code)
                .toList();
    }
}
