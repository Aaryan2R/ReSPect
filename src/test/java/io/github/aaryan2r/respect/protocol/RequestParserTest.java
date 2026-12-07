package io.github.aaryan2r.respect.protocol;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.aaryan2r.respect.error.ProtocolException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class RequestParserTest {
    @Test
    void parsesRequestFedOneByteAtATime() {
        RequestParser parser = new RequestParser();
        byte[] request = ascii("*2\r\n$4\r\nECHO\r\n$2\r\nhi\r\n");

        for (int i = 0; i < request.length - 1; i++) {
            parser.feed(request, i, 1);
            assertTrue(parser.next().isEmpty());
        }
        parser.feed(request, request.length - 1, 1);

        List<byte[]> arguments = parser.next().orElseThrow();
        assertEquals("ECHO", text(arguments.get(0)));
        assertEquals("hi", text(arguments.get(1)));
        assertEquals(request.length, parser.consumedBytes());
    }

    @Test
    void parsesPipelinedCommandsInOrder() {
        RequestParser parser = new RequestParser();
        parser.feed(ascii("*1\r\n$4\r\nPING\r\n*2\r\n$4\r\nECHO\r\n$1\r\nx\r\n"));

        assertEquals("PING", text(parser.next().orElseThrow().get(0)));
        List<byte[]> second = parser.next().orElseThrow();
        assertEquals("ECHO", text(second.get(0)));
        assertEquals("x", text(second.get(1)));
        assertTrue(parser.next().isEmpty());
    }

    @Test
    void incompleteCommandDoesNotConsumeBytes() {
        RequestParser parser = new RequestParser();
        parser.feed(ascii("*2\r\n$4\r\nECHO\r\n$3\r\na"));

        assertTrue(parser.next().isEmpty());
        assertEquals(0, parser.consumedBytes());
        parser.feed(ascii("bc\r\n"));

        assertEquals("abc", text(parser.next().orElseThrow().get(1)));
    }

    @Test
    void bulkPayloadIsBinarySafe() {
        byte[] argument = {0, (byte) 0xff, '\r', '\n'};
        RespWriter writer = new RespWriter();
        RequestParser parser = new RequestParser();
        parser.feed(writer.encodeCommand(List.of(ascii("ECHO"), argument)));

        assertArrayEquals(argument, parser.next().orElseThrow().get(1));
    }

    @Test
    void parsesInlineWhitespaceAndLfLineEndings() {
        RequestParser parser = new RequestParser();
        parser.feed(ascii("  SET   key value\nPING\r\n"));

        List<byte[]> set = parser.next().orElseThrow();
        assertEquals(List.of("SET", "key", "value"), set.stream().map(RequestParserTest::text).toList());
        assertEquals("PING", text(parser.next().orElseThrow().get(0)));
    }

    @Test
    void ignoresEmptyArrayAndBlankInlineLine() {
        RequestParser parser = new RequestParser();
        parser.feed(ascii("*0\r\n\r\n"));

        assertTrue(parser.next().orElseThrow().isEmpty());
        assertTrue(parser.next().orElseThrow().isEmpty());
    }

    @Test
    void rejectsMalformedArrayAndBulkHeaders() {
        assertProtocolError("*abc\r\n", "invalid multibulk length");
        assertProtocolError("*1\r\n$abc\r\n", "invalid bulk length");
        assertProtocolError("*1\r\n$-5\r\n", "invalid bulk length");
        assertProtocolError("*1\r\n:5\r\n", "expected '$'");
    }

    @Test
    void rejectsInvalidPayloadTerminatorAndBareRespLineFeed() {
        assertProtocolError("*1\r\n$1\r\nx!!", "terminated by CRLF");
        assertProtocolError("*1\n$4\r\nPING\r\n", "expected CRLF");
    }

    @Test
    void rejectsArgumentAndBulkLimits() {
        assertProtocolError("*1025\r\n", "invalid multibulk length");
        assertProtocolError("*1\r\n$16777217\r\n", "invalid bulk length");
    }

    @Test
    void rejectsOversizedInlineLine() {
        RequestParser parser = new RequestParser();
        parser.feed(ascii("x".repeat(RequestParser.MAX_INLINE_LENGTH + 1) + "\n"));

        assertThrows(ProtocolException.class, parser::next);
    }

    @Test
    void malformedInputDoesNotProduceACommand() {
        RequestParser parser = new RequestParser();
        parser.feed(ascii("*1\r\n$4\r\nPING"));

        assertFalse(parser.next().isPresent());
    }

    private static void assertProtocolError(String input, String message) {
        RequestParser parser = new RequestParser();
        parser.feed(ascii(input));
        assertTrue(assertThrows(ProtocolException.class, parser::next)
                .getMessage().contains(message));
    }

    private static byte[] ascii(String value) {
        return value.getBytes(StandardCharsets.US_ASCII);
    }

    private static String text(byte[] value) {
        return new String(value, StandardCharsets.UTF_8);
    }
}
