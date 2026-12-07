package io.github.aaryan2r.respect.protocol;

import io.github.aaryan2r.respect.error.ProtocolException;
import java.util.Arrays;
import java.util.Objects;

final class RespBuffer {
    private byte[] bytes = new byte[8192];
    private int readPosition;
    private int writePosition;
    private long consumedBytes;

    void append(byte[] source, int offset, int length) {
        Objects.checkFromIndexSize(offset, length, source.length);
        ensureCapacity(length);
        System.arraycopy(source, offset, bytes, writePosition, length);
        writePosition += length;
    }

    int readPosition() {
        return readPosition;
    }

    int writePosition() {
        return writePosition;
    }

    int available() {
        return writePosition - readPosition;
    }

    byte byteAt(int index) {
        return bytes[index];
    }

    byte[] copyRange(int start, int length) {
        return Arrays.copyOfRange(bytes, start, start + length);
    }

    int findLineFeed(int start, int maximumLength) {
        for (int i = start; i < writePosition; i++) {
            if (i - start > maximumLength) {
                throw new ProtocolException("line is too long");
            }
            if (bytes[i] == '\n') {
                return i;
            }
        }
        if (writePosition - start > maximumLength + 1) {
            throw new ProtocolException("line is too long");
        }
        return -1;
    }

    void consumeTo(int position) {
        if (position < readPosition || position > writePosition) {
            throw new IllegalArgumentException("invalid buffer position");
        }
        consumedBytes += position - readPosition;
        readPosition = position;
        if (readPosition == writePosition) {
            readPosition = 0;
            writePosition = 0;
        } else if (readPosition > bytes.length / 2) {
            compact();
        }
    }

    long consumedBytes() {
        return consumedBytes;
    }

    private void ensureCapacity(int additional) {
        if (bytes.length - writePosition >= additional) {
            return;
        }
        if (readPosition > 0) {
            compact();
        }
        if (bytes.length - writePosition >= additional) {
            return;
        }
        int required = Math.addExact(writePosition, additional);
        int capacity = bytes.length;
        while (capacity < required) {
            capacity = Math.max(capacity << 1, required);
        }
        bytes = Arrays.copyOf(bytes, capacity);
    }

    private void compact() {
        int remaining = available();
        System.arraycopy(bytes, readPosition, bytes, 0, remaining);
        readPosition = 0;
        writePosition = remaining;
    }
}
