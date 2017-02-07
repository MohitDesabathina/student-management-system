package sms.db;

/** The connection failed during commit, so the change may or may not have been saved. */
public final class UnknownOutcomeException extends RetryLaterException {
    UnknownOutcomeException(int attempt, Throwable cause) {
        super("UNKNOWN", attempt,
                "The connection was lost while saving. Check before trying again; repeating the request is safe.",
                cause);
    }
}
