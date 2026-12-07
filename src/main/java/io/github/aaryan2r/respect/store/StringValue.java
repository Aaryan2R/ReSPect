package io.github.aaryan2r.respect.store;

import java.util.Objects;

public final class StringValue extends Value {
    private final byte[] bytes;

    public StringValue(byte[] bytes) {
        this.bytes = Objects.requireNonNull(bytes, "bytes").clone();
    }

    public byte[] bytes() {
        return bytes.clone();
    }

    @Override
    public String typeName() {
        return "string";
    }
}
