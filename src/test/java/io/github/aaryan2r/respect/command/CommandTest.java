package io.github.aaryan2r.respect.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.aaryan2r.respect.error.CommandException;
import io.github.aaryan2r.respect.error.NotAnIntegerException;
import io.github.aaryan2r.respect.error.SyntaxException;
import io.github.aaryan2r.respect.error.WrongArityException;
import io.github.aaryan2r.respect.protocol.ArrayReply;
import io.github.aaryan2r.respect.protocol.BulkString;
import io.github.aaryan2r.respect.protocol.ErrorReply;
import io.github.aaryan2r.respect.protocol.IntegerReply;
import io.github.aaryan2r.respect.protocol.RespValue;
import io.github.aaryan2r.respect.protocol.SimpleString;
import io.github.aaryan2r.respect.store.Store;
import io.github.aaryan2r.respect.store.StringValue;
import io.github.aaryan2r.respect.util.Clock;
import io.github.aaryan2r.respect.util.ServerMetrics;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CommandTest {
    private MutableClock clock;
    private Store store;
    private CommandRegistry commands;
    private CommandContext context;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(10_000);
        store = new Store();
        commands = CommandRegistry.standard();
        context = new CommandContext(store, clock, new ServerMetrics(clock),
                false, true, "always", "1.0.0");
    }

    @Test
    void registryContainsEveryV1CommandAndIsCaseInsensitive() {
        assertEquals(18, commands.size());
        assertInstanceOf(PingCommand.class, commands.lookup("ping"));
        assertInstanceOf(IncrCommand.class, commands.lookup("DECR"));
    }

    @Test
    void pingEchoQuitAndCompatibilityRepliesMatchResp2() {
        assertEquals(new SimpleString("PONG"), reply("PING"));
        assertEquals(new BulkString(bytes("hello")), reply("PING", "hello"));
        assertEquals(new BulkString(bytes("echo")), reply("ECHO", "echo"));
        assertTrue(execute("QUIT").closeConnection());
        assertEquals(new ArrayReply(List.of()), reply("COMMAND", "DOCS"));
        assertTrue(((ErrorReply) reply("HELLO", "3")).message().startsWith("ERR unknown command 'hello'"));
    }

    @Test
    void setGetDelAndExistsHandleMissingAndDuplicateKeys() {
        assertEquals(new SimpleString("OK"), reply("SET", "key", "value"));
        assertArrayEquals(bytes("value"), ((BulkString) reply("GET", "key")).value());
        assertEquals(new IntegerReply(2), reply("EXISTS", "key", "key"));
        assertEquals(new IntegerReply(1), reply("DEL", "key", "missing"));
        assertEquals(new BulkString(null), reply("GET", "key"));
    }

    @Test
    void setOptionsAreCaseInsensitiveAndAofStoresTheAbsoluteDeadline() {
        CommandResult result = execute("SET", "key", "value", "ex", "10", "nx");

        assertEquals(new SimpleString("OK"), result.reply());
        assertEquals(OptionalLong.of(20_000), store.expireAt("key", clock.millis()));
        assertEquals(List.of(
                List.of("SET", "key", "value", "PXAT", "20000")), result.aofRecords().stream()
                .map(CommandTest::recordText).toList());
    }

    @Test
    void setConditionalNoOpsDoNotWriteAndPlainSetClearsTtl() {
        reply("SET", "key", "old", "PX", "5000");
        CommandResult nx = execute("SET", "key", "new", "NX");
        assertEquals(new BulkString(null), nx.reply());
        assertTrue(nx.aofRecords().isEmpty());
        assertEquals(new BulkString(null), reply("SET", "missing", "new", "XX"));

        reply("SET", "key", "new");
        assertEquals(OptionalLong.empty(), store.expireAt("key", clock.millis()));
        assertArrayEquals(bytes("new"), ((BulkString) reply("GET", "key")).value());
    }

    @Test
    void setRejectsConflictingMalformedAndExpiredOptions() {
        assertThrows(SyntaxException.class, () -> execute("SET", "k", "v", "NX", "XX"));
        assertThrows(SyntaxException.class, () -> execute("SET", "k", "v", "EX", "1", "PX", "1"));
        assertThrows(SyntaxException.class, () -> execute("SET", "k", "v", "EX"));
        assertThrows(SyntaxException.class, () -> execute("SET", "k", "v", "unknown"));
        assertTrue(assertThrows(CommandException.class,
                () -> execute("SET", "k", "v", "EX", "0")).getMessage().contains("invalid expire time"));
        assertThrows(NotAnIntegerException.class, () -> execute("SET", "k", "v", "EX", "x"));
    }

    @Test
    void incrementsAreCanonicalCheckedForOverflowAndPreserveTtl() {
        assertEquals(new IntegerReply(1), reply("INCR", "count"));
        assertEquals(new IntegerReply(0), reply("DECR", "count"));
        reply("SET", "expiring", "5", "EX", "20");
        OptionalLong deadline = store.expireAt("expiring", clock.millis());
        assertEquals(new IntegerReply(6), reply("INCR", "expiring"));
        assertEquals(deadline, store.expireAt("expiring", clock.millis()));

        for (String invalid : List.of("+5", "05", "-0", "5.0", "abc")) {
            reply("SET", "bad", invalid);
            assertThrows(NotAnIntegerException.class, () -> execute("INCR", "bad"));
            assertArrayEquals(bytes(invalid), ((BulkString) reply("GET", "bad")).value());
        }
        reply("SET", "max", Long.toString(Long.MAX_VALUE));
        assertTrue(assertThrows(CommandException.class,
                () -> execute("INCR", "max")).getMessage().contains("would overflow"));
    }

    @Test
    void expiryCommandsReturnRedisStyleResultsAndLogAbsoluteEffects() {
        reply("SET", "key", "value");
        assertEquals(new IntegerReply(1), reply("EXPIRE", "key", "5"));
        assertEquals(List.of("PEXPIREAT", "key", "15000"),
                recordText(execute("PEXPIREAT", "key", "15000").aofRecords().get(0)));
        assertEquals(new IntegerReply(5), reply("TTL", "key"));
        assertEquals(new IntegerReply(1), reply("PERSIST", "key"));
        assertEquals(new IntegerReply(-1), reply("TTL", "key"));
        assertEquals(new IntegerReply(0), reply("EXPIRE", "missing", "5"));
        assertEquals(new IntegerReply(1), reply("EXPIRE", "key", "0"));
        assertEquals(new IntegerReply(-2), reply("TTL", "key"));
    }

    @Test
    void pastPexpireAtDeletesAndDbsizeFlushDbAndInfoWork() {
        reply("SET", "key", "value");
        assertEquals(new IntegerReply(1), reply("PEXPIREAT", "key", "9999"));
        assertEquals(new IntegerReply(0), reply("DBSIZE"));
        reply("SET", "a", "1");
        reply("SET", "b", "2");
        assertEquals(new IntegerReply(2), reply("DBSIZE"));
        assertEquals(new SimpleString("OK"), reply("FLUSHDB", "ASYNC"));
        assertEquals(new IntegerReply(0), reply("DBSIZE"));
        String info = new String(((BulkString) reply("INFO")).value(), StandardCharsets.UTF_8);
        assertTrue(info.contains("respect_version:1.0.0"));
        assertTrue(info.contains("aof_fsync_policy:always"));
    }

    @Test
    void syntaxWrongArityAndUnknownCommandResponsesAreSpecific() {
        assertThrows(WrongArityException.class, () -> {
            Command command = commands.lookup("get");
            command.validateArity(3);
        });
        assertThrows(SyntaxException.class, () -> execute("FLUSHDB", "bad"));
        assertTrue(((ErrorReply) reply("HELLO")).message().startsWith("ERR unknown command"));
        assertFalse(commands.lookup("unknown") != null);
    }

    private RespValue reply(String... arguments) {
        return execute(arguments).reply();
    }

    private CommandResult execute(String... arguments) {
        List<byte[]> encoded = new ArrayList<>(arguments.length);
        for (String argument : arguments) {
            encoded.add(bytes(argument));
        }
        Command command = commands.lookup(arguments[0]);
        if (command == null) {
            throw new IllegalArgumentException("test command not registered");
        }
        command.validateArity(encoded.size());
        return command.execute(context, encoded);
    }

    private static List<String> recordText(List<byte[]> record) {
        return record.stream().map(bytes -> new String(bytes, StandardCharsets.UTF_8)).toList();
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private static final class MutableClock implements Clock {
        private long now;

        private MutableClock(long now) {
            this.now = now;
        }

        @Override
        public long millis() {
            return now;
        }

        private void advance(long milliseconds) {
            now += milliseconds;
        }
    }
}
