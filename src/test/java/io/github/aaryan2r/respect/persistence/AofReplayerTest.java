package io.github.aaryan2r.respect.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.aaryan2r.respect.command.CommandRegistry;
import io.github.aaryan2r.respect.error.PersistenceException;
import io.github.aaryan2r.respect.protocol.BulkString;
import io.github.aaryan2r.respect.server.CommandExecutor;
import io.github.aaryan2r.respect.store.Store;
import io.github.aaryan2r.respect.util.Clock;
import io.github.aaryan2r.respect.util.ServerMetrics;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AofReplayerTest {
    @TempDir
    Path directory;

    @Test
    void replaysWritesWithoutAppendingThemAgain() throws Exception {
        Path path = directory.resolve("respect.aof");
        try (AofWriter initial = new AofWriter(path, FsyncPolicy.ALWAYS)) {
            initial.append(List.of(
                    List.of(bytes("SET"), bytes("count"), bytes("1")),
                    List.of(bytes("INCR"), bytes("count"))));
        }
        long originalSize = Files.size(path);
        Store store = new Store();
        try (CommandExecutor executor = executor(store, new MutableClock(10_000))) {
            try (AofWriter writer = new AofWriter(path, FsyncPolicy.ALWAYS)) {
                executor.setAofWriter(writer);
                assertEquals(2, new AofReplayer().replay(path, executor));
                assertEquals(originalSize, Files.size(path));
            }
            BulkString value = (BulkString) executor.submit(
                    List.of(bytes("GET"), bytes("count"))).get().reply();
            assertEquals("2", text(value.value()));
        }
    }

    @Test
    void replaysAbsoluteExpiryAgainstTheCurrentClock() throws Exception {
        Path path = directory.resolve("expiry.aof");
        try (AofWriter writer = new AofWriter(path, FsyncPolicy.ALWAYS)) {
            writer.append(List.of(
                    List.of(bytes("SET"), bytes("key"), bytes("value")),
                    List.of(bytes("PEXPIREAT"), bytes("key"), bytes("15000"))));
        }
        Store store = new Store();
        try (CommandExecutor executor = executor(store, new MutableClock(12_000))) {
            assertEquals(2, new AofReplayer().replay(path, executor));
            assertEquals(3, store.ttlSeconds("key", 12_000));
        }
        Store expiredStore = new Store();
        try (CommandExecutor executor = executor(expiredStore, new MutableClock(15_000))) {
            new AofReplayer().replay(path, executor);
            assertEquals(-2, expiredStore.ttlSeconds("key", 15_000));
        }
    }

    @Test
    void truncatesOnlyAnIncompleteFinalRecord() throws Exception {
        Path path = directory.resolve("truncated.aof");
        byte[] complete = new io.github.aaryan2r.respect.protocol.RespWriter()
                .encodeCommand(List.of(bytes("SET"), bytes("key"), bytes("value")));
        Files.write(path, concat(complete, ascii("*2\r\n$3\r\n")));

        try (CommandExecutor executor = executor(new Store(), new MutableClock(0))) {
            assertEquals(1, new AofReplayer().replay(path, executor));
        }
        assertEquals(complete.length, Files.size(path));
    }

    @Test
    void refusesToStartOnCorruptionBeforeTheEnd() throws Exception {
        Path path = directory.resolve("corrupt.aof");
        byte[] complete = new io.github.aaryan2r.respect.protocol.RespWriter()
                .encodeCommand(List.of(bytes("SET"), bytes("key"), bytes("value")));
        Files.write(path, concat(complete, ascii("*abc\r\n")));

        try (CommandExecutor executor = executor(new Store(), new MutableClock(0))) {
            PersistenceException exception = assertThrows(PersistenceException.class,
                    () -> new AofReplayer().replay(path, executor));
            assertTrue(exception.getMessage().contains("byte offset " + complete.length));
        }
    }

    @Test
    void missingAofIsAnEmptyDatabase() throws Exception {
        Path path = directory.resolve("missing.aof");
        try (CommandExecutor executor = executor(new Store(), new MutableClock(0))) {
            assertEquals(0, new AofReplayer().replay(path, executor));
        }
        assertTrue(Files.notExists(path));
    }

    private static CommandExecutor executor(Store store, Clock clock) {
        return new CommandExecutor(CommandRegistry.standard(), store, clock, new ServerMetrics(clock),
                true, "always", exception -> {
                    throw new AssertionError("Unexpected persistence failure", exception);
                });
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] ascii(String value) {
        return value.getBytes(StandardCharsets.US_ASCII);
    }

    private static byte[] concat(byte[] first, byte[] second) {
        byte[] combined = java.util.Arrays.copyOf(first, first.length + second.length);
        System.arraycopy(second, 0, combined, first.length, second.length);
        return combined;
    }

    private static String text(byte[] value) {
        return new String(value, StandardCharsets.UTF_8);
    }

    private static final class MutableClock implements Clock {
        private final long now;

        private MutableClock(long now) {
            this.now = now;
        }

        @Override
        public long millis() {
            return now;
        }
    }
}
