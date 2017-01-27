package sms.domain;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Optional;

public enum Grade {
    A("A", "4.0"), A_MINUS("A-", "3.7"), B_PLUS("B+", "3.3"), B("B", "3.0"), B_MINUS("B-", "2.7"),
    C_PLUS("C+", "2.3"), C("C", "2.0"), C_MINUS("C-", "1.7"), D("D", "1.0"), F("F", "0.0");

    private final String letter;
    private final BigDecimal points;

    Grade(String letter, String points) {
        this.letter = letter;
        this.points = new BigDecimal(points);
    }

    public static Optional<Grade> parse(String letter) {
        return Arrays.stream(values()).filter(g -> g.letter.equals(letter)).findFirst();
    }

    /** The lowest grade worth at least {@code points}, which is how a minimum reads to a student. */
    public static Grade lowestWorth(BigDecimal points) {
        Grade lowest = A;
        for (Grade grade : values()) {
            if (grade.points.compareTo(points) >= 0) {
                lowest = grade;
            }
        }
        return lowest;
    }

    /** For letters read back from the database. */
    public static Grade of(String letter) {
        return parse(letter).orElseThrow(() -> new IllegalArgumentException("Unknown grade " + letter));
    }

    public String letter() {
        return letter;
    }

    public BigDecimal points() {
        return points;
    }
}
