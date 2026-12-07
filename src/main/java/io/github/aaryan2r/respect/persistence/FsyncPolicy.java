package io.github.aaryan2r.respect.persistence;

import java.util.Locale;

public enum FsyncPolicy {
    ALWAYS,
    EVERYSEC,
    NO;

    public static FsyncPolicy parse(String value) {
        return valueOf(value.toUpperCase(Locale.ROOT));
    }

    public String configValue() {
        return name().toLowerCase(Locale.ROOT);
    }
}
