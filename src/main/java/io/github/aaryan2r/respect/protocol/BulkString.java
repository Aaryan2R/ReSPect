package io.github.aaryan2r.respect.protocol;

import java.util.Arrays;

public final class BulkString implements RespValue {
    private final byte[] value;

    public BulkString(byte[] value) {
        this.value = value == null ? null : value.clone();
    }

    public byte[] value() {
        return value == null ? null : value.clone();
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof BulkString bulk && Arrays.equals(value, bulk.value);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(value);
    }
}
