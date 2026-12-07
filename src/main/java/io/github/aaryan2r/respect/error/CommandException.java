package io.github.aaryan2r.respect.error;

public class CommandException extends RespectException {
    public CommandException(String message) {
        super(message);
    }

    public CommandException(String message, Throwable cause) {
        super(message, cause);
    }
}
