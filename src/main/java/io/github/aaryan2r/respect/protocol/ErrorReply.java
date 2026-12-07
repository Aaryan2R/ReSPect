package io.github.aaryan2r.respect.protocol;

import java.util.Objects;

public record ErrorReply(String message) implements RespValue {
    public ErrorReply {
        Objects.requireNonNull(message, "message");
    }
}
