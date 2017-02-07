package sms.db;

/** The database stayed contended through every retry. Nothing was saved. */
public final class BusyException extends RetryLaterException {
    BusyException(int attempt, Throwable cause) {
        super("BUSY", attempt, "The system is busy. Nothing was saved; please try again.", cause);
    }
}
