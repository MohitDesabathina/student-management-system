package sms.db;

/** The database could not be reached, or the connection broke before the commit. */
public final class UnavailableException extends RetryLaterException {
    UnavailableException(int attempt, Throwable cause) {
        super("UNAVAILABLE", attempt, "The database is not available. Nothing was saved; please try again.", cause);
    }
}
