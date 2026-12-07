package io.github.aaryan2r.respect.protocol;

import java.util.Objects;

public record SimpleString(String value) implements RespValue {
    public SimpleString {
        Objects.requireNonNull(value, "value");
    }
}
