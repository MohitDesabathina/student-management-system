package sms.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** sum(points x credits) / sum(credits), 2 decimals, HALF_UP. Every graded attempt counts. */
public final class Gpa {
    public record Graded(int credits, Grade grade) {
    }

    private Gpa() {
    }

    /** "n/a" when nothing is graded. */
    public static String of(List<Graded> courses) {
        if (courses.isEmpty()) {
            return "n/a";
        }
        BigDecimal points = courses.stream()
                .map(c -> c.grade().points().multiply(BigDecimal.valueOf(c.credits())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        int credits = courses.stream().mapToInt(Graded::credits).sum();
        return points.divide(BigDecimal.valueOf(credits), 2, RoundingMode.HALF_UP).toPlainString();
    }
}
