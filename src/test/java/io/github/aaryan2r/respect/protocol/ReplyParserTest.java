package io.github.aaryan2r.respect.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.aaryan2r.respect.error.ProtocolException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class ReplyParserTest {
    @Test
    void parsesSimpleIntegerNullBulkAndNestedArrayReplies() {
        ReplyParser parser = new ReplyParser();
        parser.feed(ascii("+OK\r\n:42\r\n$-1\r\n*2\r\n$3\r\nfoo\r\n-ERR bad\r\n"));

        assertEquals(new SimpleString("OK"), parser.next().orElseThrow());
        assertEquals(new IntegerReply(42), parser.next().orElseThrow());
        assertTrue(((BulkString) parser.next().orElseThrow()).value() == null);
        ArrayReply array = (ArrayReply) parser.next().orElseThrow();
        assertEquals(2, array.values().size());
        assertEquals("foo", new String(((BulkString) array.values().get(0)).value(), StandardCharsets.UTF_8));
        assertEquals(new ErrorReply("ERR bad"), array.values().get(1));
    }

    @Test
    void parsesRepliesFedOneByteAtATime() {
        ReplyParser parser = new ReplyParser();
        byte[] reply = ascii("$4\r\nPING\r\n");
        for (int i = 0; i < reply.length; i++) {
            parser.feed(new byte[] {reply[i]});
            if (i < reply.length - 1) {
                assertTrue(parser.next().isEmpty());
            }
        }

        assertEquals("PING", new String(
                ((BulkString) parser.next().orElseThrow()).value(), StandardCharsets.UTF_8));
    }

    @Test
    void parsesNullArrayAndEmptyArrayDifferently() {
        ReplyParser parser = new ReplyParser();
        parser.feed(ascii("*-1\r\n*0\r\n"));

        assertEquals(null, ((ArrayReply) parser.next().orElseThrow()).values());
        assertTrue(((ArrayReply) parser.next().orElseThrow()).values().isEmpty());
    }

    @Test
    void rejectsMalformedReplyTypesAndBulkTerminators() {
        ReplyParser unknown = new ReplyParser();
        unknown.feed(ascii("?x\r\n"));
        assertInstanceOf(ProtocolException.class, assertThrows(ProtocolException.class, unknown::next));

        ReplyParser badBulk = new ReplyParser();
        badBulk.feed(ascii("$1\r\nx!!"));
        assertThrows(ProtocolException.class, badBulk::next);
    }

    private static byte[] ascii(String value) {
        return value.getBytes(StandardCharsets.US_ASCII);
    }
}
