package io.github.aaryan2r.respect.util;

public final class SystemClock implements Clock {
    @Override
    public long millis() {
        return System.currentTimeMillis();
    }
}
