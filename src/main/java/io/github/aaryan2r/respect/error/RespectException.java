package io.github.aaryan2r.respect.error;

public class RespectException extends RuntimeException {
    public RespectException(String message) {
        super(message);
    }

    public RespectException(String message, Throwable cause) {
        super(message, cause);
    }
}
