package sms.db;

import java.sql.SQLException;

/** A database failure that the caller cannot fix. */
public class DatabaseException extends RuntimeException {
    public DatabaseException(SQLException cause) {
        super(cause.getMessage(), cause);
    }
}
