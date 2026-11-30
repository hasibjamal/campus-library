package edu.campus.library.infra.persistence.sqlite;

/** A database error, unchecked so it can cross the Repository interface. */
public class DataAccessException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public DataAccessException(String message, Throwable cause) {
        super(message, cause);
    }
}
