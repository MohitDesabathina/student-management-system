package sms.db;

import java.sql.SQLException;

/**
 * The request could not be completed for a reason that may pass; the web layer answers 503. Carries what
 * the log needs. Database messages stay out of it, because they can quote stored values.
 */
public abstract class RetryLaterException extends RuntimeException {
    private final String code;
    private final int attempt;

    RetryLaterException(String code, int attempt, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
        this.attempt = attempt;
    }

    public String code() {
        return code;
    }

    /** Which try of the transaction failed, from 1. */
    public int attempt() {
        return attempt;
    }

    /** Null when the failure carried none. */
    public String sqlState() {
        return getCause() instanceof SQLException sql ? sql.getSQLState() : null;
    }
}
