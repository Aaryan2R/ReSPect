package io.github.aaryan2r.respect.protocol;

import io.github.aaryan2r.respect.error.ProtocolException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class RequestParser {
    public static final int MAX_ARGUMENTS = 1024;
    public static final int MAX_BULK_LENGTH = 16 * 1024 * 1024;
    public static final int MAX_INLINE_LENGTH = 64 * 1024;
    private static final int MAX_HEADER_LENGTH = 64 * 1024;

    private final RespBuffer buffer = new RespBuffer();

    public void feed(byte[] bytes) {
        feed(bytes, 0, bytes.length);
    }

    public void feed(byte[] bytes, int offset, int length) {
        buffer.append(bytes, offset, length);
    }

    public Optional<List<byte[]>> next() {
        if (buffer.available() == 0) {
            return Optional.empty();
        }

        int start = buffer.readPosition();
        if (buffer.byteAt(start) == '*') {
            return parseArray(start);
        }
        return parseInline(start);
    }

    public long consumedBytes() {
        return buffer.consumedBytes();
    }

    public boolean hasPendingBytes() {
        return buffer.available() > 0;
    }

    private Optional<List<byte[]>> parseArray(int start) {
        Line countLine = readRespLine(start);
        if (countLine == null) {
            return Optional.empty();
        }
        int count = parseInteger(countLine.text().substring(1), "invalid multibulk length");
        if (count <= 0) {
            buffer.consumeTo(countLine.nextPosition());
            return Optional.of(List.of());
        }
        if (count > MAX_ARGUMENTS) {
            throw new ProtocolException("invalid multibulk length");
        }

        int cursor = countLine.nextPosition();
        List<byte[]> arguments = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            Line lengthLine = readRespLine(cursor);
            if (lengthLine == null) {
                return Optional.empty();
            }
            String header = lengthLine.text();
            if (header.isEmpty() || header.charAt(0) != '$') {
                char actual = header.isEmpty() ? '\0' : header.charAt(0);
                throw new ProtocolException("expected '$', got '" + actual + "'");
            }
            int length = parseInteger(header.substring(1), "invalid bulk length");
            if (length < 0 || length > MAX_BULK_LENGTH) {
                throw new ProtocolException("invalid bulk length");
            }

            cursor = lengthLine.nextPosition();
            if (buffer.writePosition() - cursor < length + 2) {
                return Optional.empty();
            }
            int terminator = cursor + length;
            if (buffer.byteAt(terminator) != '\r' || buffer.byteAt(terminator + 1) != '\n') {
                throw new ProtocolException("bulk string is not terminated by CRLF");
            }
            arguments.add(buffer.copyRange(cursor, length));
            cursor = terminator + 2;
        }

        buffer.consumeTo(cursor);
        return Optional.of(List.copyOf(arguments));
    }

    private Optional<List<byte[]>> parseInline(int start) {
        int lineFeed = buffer.findLineFeed(start, MAX_INLINE_LENGTH + 1);
        if (lineFeed < 0) {
            return Optional.empty();
        }
        int lineEnd = lineFeed;
        if (lineEnd > start && buffer.byteAt(lineEnd - 1) == '\r') {
            lineEnd--;
        }
        if (lineEnd - start > MAX_INLINE_LENGTH) {
            throw new ProtocolException("too big inline request");
        }
        String line = new String(buffer.copyRange(start, lineEnd - start), StandardCharsets.UTF_8);
        buffer.consumeTo(lineFeed + 1);
        String trimmed = line.trim();
        if (trimmed.isEmpty()) {
            return Optional.of(List.of());
        }
        String[] parts = trimmed.split("\\s+");
        if (parts.length > MAX_ARGUMENTS) {
            throw new ProtocolException("too many inline arguments");
        }
        List<byte[]> arguments = new ArrayList<>(parts.length);
        for (String part : parts) {
            arguments.add(part.getBytes(StandardCharsets.UTF_8));
        }
        return Optional.of(List.copyOf(arguments));
    }

    private Line readRespLine(int start) {
        int lineFeed = buffer.findLineFeed(start, MAX_HEADER_LENGTH + 1);
        if (lineFeed < 0) {
            return null;
        }
        if (lineFeed == start || buffer.byteAt(lineFeed - 1) != '\r') {
            throw new ProtocolException("expected CRLF");
        }
        String line = new String(buffer.copyRange(start, lineFeed - start - 1), StandardCharsets.US_ASCII);
        return new Line(line, lineFeed + 1);
    }

    private static int parseInteger(String value, String error) {
        if (value.isEmpty()) {
            throw new ProtocolException(error);
        }
        int digitStart = value.charAt(0) == '-' ? 1 : 0;
        if (digitStart == value.length()) {
            throw new ProtocolException(error);
        }
        for (int i = digitStart; i < value.length(); i++) {
            if (value.charAt(i) < '0' || value.charAt(i) > '9') {
                throw new ProtocolException(error);
            }
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            throw new ProtocolException(error, exception);
        }
    }

    private record Line(String text, int nextPosition) {
    }
}
