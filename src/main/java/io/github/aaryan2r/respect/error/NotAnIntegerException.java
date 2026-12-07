package io.github.aaryan2r.respect.error;

public final class NotAnIntegerException extends CommandException {
    public NotAnIntegerException() {
        super("value is not an integer or out of range");
    }
}
