package io.github.aaryan2r.respect.persistence;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertSame;

import io.github.aaryan2r.respect.command.CommandRegistry;
import io.github.aaryan2r.respect.error.PersistenceException;
import io.github.aaryan2r.respect.server.CommandExecutor;
import io.github.aaryan2r.respect.store.Store;
import io.github.aaryan2r.respect.util.Clock;
import io.github.aaryan2r.respect.util.ServerMetrics;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AofWriterTest {
    @TempDir
    Path directory;

    @Test
    void appendsRespEncodedRecordsInOrder() throws Exception {
        Path path = directory.resolve("data").resolve("respect.aof");
        try (AofWriter writer = new AofWriter(path, FsyncPolicy.ALWAYS)) {
            writer.append(List.of(
                    List.of(bytes("SET"), bytes("k"), bytes("v")),
                    List.of(bytes("PEXPIREAT"), bytes("k"), bytes("12345"))));
        }

        assertArrayEquals(ascii("*3\r\n$3\r\nSET\r\n$1\r\nk\r\n$1\r\nv\r\n"
                + "*3\r\n$9\r\nPEXPIREAT\r\n$1\r\nk\r\n$5\r\n12345\r\n"),
                Files.readAllBytes(path));
    }

    @Test
    void everySecondAndNoPoliciesStillAppendAndCloseCleanly() throws Exception {
        for (FsyncPolicy policy : List.of(FsyncPolicy.EVERYSEC, FsyncPolicy.NO)) {
            Path path = directory.resolve(policy.name() + ".aof");
            try (AofWriter writer = new AofWriter(path, policy)) {
                writer.append(List.of(List.of(bytes("INCR"), bytes("n"))));
                writer.flushIfDirty();
            }
            assertArrayEquals(ascii("*2\r\n$4\r\nINCR\r\n$1\r\nn\r\n"), Files.readAllBytes(path));
        }
    }

    @Test
    void operationsAfterCloseFailExplicitly() throws Exception {
        AofWriter writer = new AofWriter(directory.resolve("closed.aof"), FsyncPolicy.NO);
        writer.close();

        assertThrows(PersistenceException.class,
                () -> writer.append(List.of(List.of(bytes("SET"), bytes("k"), bytes("v")))));
    }

    @Test
    void persistenceFailureFailsTheWriteAndInvokesFatalHandler() throws Exception {
        AofWriter writer = new AofWriter(directory.resolve("fatal.aof"), FsyncPolicy.NO);
        writer.close();
        AtomicReference<PersistenceException> failure = new AtomicReference<>();
        Clock clock = () -> 0;
        try (CommandExecutor executor = new CommandExecutor(CommandRegistry.standard(), new Store(),
                clock, new ServerMetrics(clock), true, "no", failure::set)) {
            executor.setAofWriter(writer);
            ExecutionException exception = assertThrows(ExecutionException.class,
                    () -> executor.submit(List.of(bytes("SET"), bytes("k"), bytes("v"))).get());
            assertSame(failure.get(), exception.getCause());
        }
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] ascii(String value) {
        return value.getBytes(StandardCharsets.US_ASCII);
    }
}
