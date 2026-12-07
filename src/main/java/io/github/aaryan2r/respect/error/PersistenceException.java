package io.github.aaryan2r.respect.error;

public final class PersistenceException extends RespectException {
    public PersistenceException(String message, Throwable cause) {
        super(message, cause);
    }

    public PersistenceException(String message) {
        super(message);
    }
}
