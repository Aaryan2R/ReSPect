package io.github.aaryan2r.respect.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.aaryan2r.respect.protocol.ArrayReply;
import io.github.aaryan2r.respect.protocol.BulkString;
import io.github.aaryan2r.respect.protocol.ErrorReply;
import io.github.aaryan2r.respect.protocol.IntegerReply;
import io.github.aaryan2r.respect.protocol.SimpleString;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class ReplyPrinterTest {
    @Test
    void printsRawAndPrettyReplies() {
        assertEquals(lines("OK", "1", "x"),
                print(new ArrayReply(List.of(new SimpleString("OK"),
                        new IntegerReply(1), new BulkString(bytes("x")))), false).output());
        assertEquals(lines("1) \"hello world\"", "2) (nil)"),
                print(new ArrayReply(List.of(new BulkString(bytes("hello world")),
                        new BulkString(null))), true).output());
        assertEquals(lines("1)", "  1) \"nested\""),
                print(new ArrayReply(List.of(new ArrayReply(List.of(
                        new BulkString(bytes("nested")))))), true).output());
    }

    @Test
    void reportsServerErrors() {
        Printed printed = print(new ErrorReply("ERR unknown command"), false);
        assertTrue(printed.error());
        assertEquals(lines("ERR unknown command"), printed.output());
    }

    private static Printed print(io.github.aaryan2r.respect.protocol.RespValue value, boolean pretty) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (PrintStream output = new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
            boolean error = ReplyPrinter.print(value, output, pretty);
            return new Printed(bytes.toString(StandardCharsets.UTF_8), error);
        }
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private static String lines(String... values) {
        return String.join(System.lineSeparator(), values) + System.lineSeparator();
    }

    private record Printed(String output, boolean error) {
    }
}
