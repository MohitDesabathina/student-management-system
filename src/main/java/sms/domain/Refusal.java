package sms.domain;

import java.util.List;

/** A request that the rules reject. Nothing is saved when this is thrown. */
public final class Refusal extends RuntimeException {
    public enum Code { FULL, CLOSED, DUPLICATE_COURSE, PREREQUISITE, GRADED, BELOW_SEATS, STALE, TOO_LARGE, INVALID, NOT_FOUND, FORBIDDEN }

    private final Code code;
    private final transient List<String> missing;

    public Refusal(Code code, String message) {
        this(code, message, List.of());
    }

    public Refusal(Code code, String message, List<String> missing) {
        super(message);
        this.code = code;
        this.missing = List.copyOf(missing);
    }

    public Code code() {
        return code;
    }

    /** Course codes still needed, for {@link Code#PREREQUISITE}. */
    public List<String> missing() {
        return missing;
    }
}
