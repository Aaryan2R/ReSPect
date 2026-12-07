package io.github.aaryan2r.respect.protocol;

import io.github.aaryan2r.respect.error.ProtocolException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class ReplyParser {
    private static final int MAX_NESTING = 64;
    private final RespBuffer buffer = new RespBuffer();

    public void feed(byte[] bytes) {
        buffer.append(bytes, 0, bytes.length);
    }

    public Optional<RespValue> next() {
        if (buffer.available() == 0) {
            return Optional.empty();
        }
        Parsed parsed = parseValue(buffer.readPosition(), 0);
        if (parsed == null) {
            return Optional.empty();
        }
        buffer.consumeTo(parsed.nextPosition());
        return Optional.of(parsed.value());
    }

    private Parsed parseValue(int start, int depth) {
        if (depth > MAX_NESTING) {
            throw new ProtocolException("reply nesting is too deep");
        }
        if (start >= buffer.writePosition()) {
            return null;
        }
        byte prefix = buffer.byteAt(start);
        if (prefix == '+' || prefix == '-') {
            Line line = readLine(start + 1);
            if (line == null) {
                return null;
            }
            RespValue value = prefix == '+'
                    ? new SimpleString(line.text())
                    : new ErrorReply(line.text());
            return new Parsed(value, line.nextPosition());
        }
        if (prefix == ':') {
            Line line = readLine(start + 1);
            if (line == null) {
                return null;
            }
            return new Parsed(new IntegerReply(parseLong(line.text(), "invalid integer reply")),
                    line.nextPosition());
        }
        if (prefix == '$') {
            return parseBulk(start);
        }
        if (prefix == '*') {
            return parseArray(start, depth);
        }
        throw new ProtocolException("unknown RESP reply type");
    }

    private Parsed parseBulk(int start) {
        Line line = readLine(start + 1);
        if (line == null) {
            return null;
        }
        int length = parseLength(line.text(), true);
        if (length == -1) {
            return new Parsed(new BulkString(null), line.nextPosition());
        }
        if (length < 0 || length > RequestParser.MAX_BULK_LENGTH) {
            throw new ProtocolException("invalid bulk length");
        }
        int cursor = line.nextPosition();
        if (buffer.writePosition() - cursor < length + 2) {
            return null;
        }
        int terminator = cursor + length;
        requireCrlf(terminator);
        return new Parsed(new BulkString(buffer.copyRange(cursor, length)), terminator + 2);
    }

    private Parsed parseArray(int start, int depth) {
        Line line = readLine(start + 1);
        if (line == null) {
            return null;
        }
        int count = parseLength(line.text(), true);
        if (count == -1) {
            return new Parsed(new ArrayReply(null), line.nextPosition());
        }
        if (count < 0 || count > RequestParser.MAX_ARGUMENTS) {
            throw new ProtocolException("invalid multibulk length");
        }
        int cursor = line.nextPosition();
        List<RespValue> values = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            Parsed item = parseValue(cursor, depth + 1);
            if (item == null) {
                return null;
            }
            values.add(item.value());
            cursor = item.nextPosition();
        }
        return new Parsed(new ArrayReply(values), cursor);
    }

    private Line readLine(int start) {
        int lineFeed = buffer.findLineFeed(start, RequestParser.MAX_INLINE_LENGTH + 1);
        if (lineFeed < 0) {
            return null;
        }
        if (lineFeed == start || buffer.byteAt(lineFeed - 1) != '\r') {
            throw new ProtocolException("expected CRLF");
        }
        String text = new String(buffer.copyRange(start, lineFeed - start - 1), StandardCharsets.UTF_8);
        return new Line(text, lineFeed + 1);
    }

    private void requireCrlf(int terminator) {
        if (buffer.byteAt(terminator) != '\r' || buffer.byteAt(terminator + 1) != '\n') {
            throw new ProtocolException("bulk string is not terminated by CRLF");
        }
    }

    private static int parseLength(String text, boolean allowNegativeOne) {
        long value = parseLong(text, "invalid length");
        if (value == -1 && allowNegativeOne) {
            return -1;
        }
        if (value < 0 || value > Integer.MAX_VALUE) {
            throw new ProtocolException("invalid length");
        }
        return (int) value;
    }

    private static long parseLong(String text, String error) {
        if (text.isEmpty()) {
            throw new ProtocolException(error);
        }
        int digitStart = text.charAt(0) == '-' ? 1 : 0;
        if (digitStart == text.length()) {
            throw new ProtocolException(error);
        }
        for (int i = digitStart; i < text.length(); i++) {
            if (text.charAt(i) < '0' || text.charAt(i) > '9') {
                throw new ProtocolException(error);
            }
        }
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException exception) {
            throw new ProtocolException(error, exception);
        }
    }

    private record Line(String text, int nextPosition) {
    }

    private record Parsed(RespValue value, int nextPosition) {
    }
}
