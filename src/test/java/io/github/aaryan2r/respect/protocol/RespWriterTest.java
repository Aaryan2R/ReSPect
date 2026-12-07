package io.github.aaryan2r.respect.protocol;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class RespWriterTest {
    private final RespWriter writer = new RespWriter();

    @Test
    void encodesSimpleErrorAndIntegerReplies() {
        assertBytes("+OK\r\n", writer.write("OK"));
        assertBytes("-ERR bad\r\n", writer.writeError("ERR bad"));
        assertBytes(":-2\r\n", writer.write(-2));
    }

    @Test
    void encodesNullEmptyAndBinaryBulkStrings() {
        assertBytes("$-1\r\n", writer.write((byte[]) null));
        assertBytes("$0\r\n\r\n", writer.write(new byte[0]));
        assertArrayEquals(new byte[] {'$', '2', '\r', '\n', 0, (byte) 0xff, '\r', '\n'},
                writer.write(new byte[] {0, (byte) 0xff}));
    }

    @Test
    void encodesArraysOfBulkStringsAndCommands() {
        byte[] expected = "*2\r\n$3\r\nGET\r\n$1\r\nk\r\n".getBytes(StandardCharsets.US_ASCII);
        assertArrayEquals(expected, writer.write(List.of(bytes("GET"), bytes("k"))));
        assertArrayEquals(expected, writer.encodeCommand(List.of(bytes("GET"), bytes("k"))));
    }

    @Test
    void encodesNestedReplyValues() {
        RespValue reply = new ArrayReply(List.of(new SimpleString("OK"),
                new IntegerReply(3), new BulkString(bytes("x"))));

        assertBytes("*3\r\n+OK\r\n:3\r\n$1\r\nx\r\n", writer.write(reply));
        assertBytes("*-1\r\n", writer.write(new ArrayReply(null)));
    }

    @Test
    void rejectsLineBreaksInSimpleAndErrorStrings() {
        assertThrows(IllegalArgumentException.class, () -> writer.write("bad\nvalue"));
        assertThrows(IllegalArgumentException.class, () -> writer.writeError("bad\rvalue"));
    }

    private static void assertBytes(String expected, byte[] actual) {
        assertArrayEquals(expected.getBytes(StandardCharsets.US_ASCII), actual);
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }
}
