package io.github.aaryan2r.respect.protocol;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

public final class RespWriter {
    private static final byte[] CRLF = {'\r', '\n'};

    public byte[] write(String simple) {
        Objects.requireNonNull(simple, "simple");
        rejectLineBreaks(simple);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        output.write('+');
        writeAscii(output, simple);
        output.writeBytes(CRLF);
        return output.toByteArray();
    }

    public byte[] writeError(String message) {
        Objects.requireNonNull(message, "message");
        rejectLineBreaks(message);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        output.write('-');
        writeAscii(output, message);
        output.writeBytes(CRLF);
        return output.toByteArray();
    }

    public byte[] write(long integer) {
        return ascii(":" + integer + "\r\n");
    }

    public byte[] write(byte[] bulk) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        if (bulk == null) {
            writeAscii(output, "$-1\r\n");
            return output.toByteArray();
        }
        writeAscii(output, "$" + bulk.length + "\r\n");
        output.writeBytes(bulk);
        output.writeBytes(CRLF);
        return output.toByteArray();
    }

    public byte[] write(List<byte[]> items) {
        Objects.requireNonNull(items, "items");
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        writeAscii(output, "*" + items.size() + "\r\n");
        for (byte[] item : items) {
            output.writeBytes(write(item));
        }
        return output.toByteArray();
    }

    public byte[] write(RespValue value) {
        Objects.requireNonNull(value, "value");
        if (value instanceof SimpleString simple) {
            return write(simple.value());
        }
        if (value instanceof ErrorReply error) {
            return writeError(error.message());
        }
        if (value instanceof IntegerReply integer) {
            return write(integer.value());
        }
        if (value instanceof BulkString bulk) {
            return write(bulk.value());
        }
        if (value instanceof ArrayReply array) {
            if (array.values() == null) {
                return ascii("*-1\r\n");
            }
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            writeAscii(output, "*" + array.values().size() + "\r\n");
            for (RespValue item : array.values()) {
                output.writeBytes(write(item));
            }
            return output.toByteArray();
        }
        throw new IllegalArgumentException("unsupported RESP value: " + value.getClass().getName());
    }

    public byte[] encodeCommand(List<byte[]> arguments) {
        return write(arguments);
    }

    private static void rejectLineBreaks(String value) {
        if (value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0) {
            throw new IllegalArgumentException("RESP line values cannot contain CR or LF");
        }
    }

    private static byte[] ascii(String value) {
        return value.getBytes(StandardCharsets.US_ASCII);
    }

    private static void writeAscii(ByteArrayOutputStream output, String value) {
        output.writeBytes(ascii(value));
    }
}
