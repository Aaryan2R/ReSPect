package io.github.aaryan2r.respect.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.aaryan2r.respect.app.Config;
import io.github.aaryan2r.respect.protocol.BulkString;
import io.github.aaryan2r.respect.protocol.ErrorReply;
import io.github.aaryan2r.respect.protocol.IntegerReply;
import io.github.aaryan2r.respect.protocol.ReplyParser;
import io.github.aaryan2r.respect.protocol.RespValue;
import io.github.aaryan2r.respect.protocol.RespWriter;
import io.github.aaryan2r.respect.protocol.SimpleString;
import io.github.aaryan2r.respect.util.Clock;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ServerIntegrationTest {
    private static final RespWriter WRITER = new RespWriter();
    @TempDir
    Path directory;

    @Test
    void serverHandlesCommandsInlineAndPipelinedReplies() throws Exception {
        try (RunningServer running = start("--no-aof")) {
            try (Client client = Client.connect(running.server.port())) {
                byte[] request = concat(
                        command("PING"),
                        command("SET", "key", "value"),
                        command("GET", "key"),
                        command("UNKNOWN", "x"));
                List<RespValue> replies = client.sendBatch(request, 4);

                assertEquals(new SimpleString("PONG"), replies.get(0));
                assertEquals(new SimpleString("OK"), replies.get(1));
                assertArrayEquals(bytes("value"), ((BulkString) replies.get(2)).value());
                assertInstanceOf(ErrorReply.class, replies.get(3));

                client.sendRaw(ascii("PING\n"));
                assertEquals(new SimpleString("PONG"), client.readReply().orElseThrow());
            }
        }
    }

    @Test
    void quitStopsProcessingFollowingPipelinedCommands() throws Exception {
        try (RunningServer running = start("--no-aof")) {
            try (Client client = Client.connect(running.server.port())) {
                List<RespValue> replies = client.sendBatch(
                        concat(command("PING"), command("QUIT"), command("PING")), 2);

                assertEquals(new SimpleString("PONG"), replies.get(0));
                assertEquals(new SimpleString("OK"), replies.get(1));
                assertTrue(client.readReply().isEmpty());
            }
        }
    }

    @Test
    void malformedRequestGetsProtocolErrorAndClosesOnlyThatClient() throws Exception {
        try (RunningServer running = start("--no-aof")) {
            try (Client malformed = Client.connect(running.server.port())) {
                malformed.sendRaw(ascii("*abc\r\n"));
                ErrorReply error = (ErrorReply) malformed.readReply().orElseThrow();
                assertTrue(error.message().startsWith("ERR Protocol error:"));
                assertTrue(malformed.readReply().isEmpty());
            }
            try (Client healthy = Client.connect(running.server.port())) {
                assertEquals(new SimpleString("PONG"), healthy.send("PING"));
            }
        }
    }

    @Test
    void maxClientsRejectsAdditionalConnections() throws Exception {
        try (RunningServer running = start("--no-aof", "--max-clients", "1");
                Client accepted = Client.connect(running.server.port())) {
            assertEquals(new SimpleString("PONG"), accepted.send("PING"));
            try (Client rejected = Client.connect(running.server.port())) {
                ErrorReply error = (ErrorReply) rejected.readReply().orElseThrow();
                assertTrue(error.message().contains("max number of clients reached"));
            }
        }
    }

    @Test
    void singleExecutorPreservesUpdatesAcrossOneHundredClients() throws Exception {
        try (RunningServer running = start("--no-aof");
                var clients = Executors.newVirtualThreadPerTaskExecutor()) {
            List<java.util.concurrent.Future<?>> tasks = new ArrayList<>();
            for (int i = 0; i < 100; i++) {
                tasks.add(clients.submit(() -> {
                    try (Client client = Client.connect(running.server.port())) {
                        ByteArrayOutputStream request = new ByteArrayOutputStream();
                        for (int j = 0; j < 100; j++) {
                            request.writeBytes(command("INCR", "shared"));
                        }
                        List<RespValue> replies = client.sendBatch(request.toByteArray(), 100);
                        assertEquals(100, replies.size());
                    } catch (IOException exception) {
                        throw new RuntimeException(exception);
                    }
                }));
            }
            for (var task : tasks) {
                task.get(60, TimeUnit.SECONDS);
            }
            try (Client client = Client.connect(running.server.port())) {
                assertEquals("10000", new String(
                        ((BulkString) client.send("GET", "shared")).value(), StandardCharsets.UTF_8));
            }
        }
    }

    @Test
    void serverReplaysAofAfterRestart() throws Exception {
        Path aof = directory.resolve("server.aof");
        try (RunningServer first = start("--aof-file", aof.toString(), "--fsync", "always")) {
            try (Client client = Client.connect(first.server.port())) {
                assertEquals(new SimpleString("OK"), client.send("SET", "persisted", "value", "EX", "10"));
                assertTrue(java.nio.file.Files.size(aof) > 0);
                assertTrue(java.nio.file.Files.readString(aof).contains("PXAT"));
            }
        }
        assertTrue(java.nio.file.Files.size(aof) > 0);

        try (RunningServer restarted = start("--aof-file", aof.toString(), "--fsync", "always");
                Client client = Client.connect(restarted.server.port())) {
            assertEquals("value", new String(
                    ((BulkString) client.send("GET", "persisted")).value(), StandardCharsets.UTF_8));
            assertEquals(new IntegerReply(10), client.send("TTL", "persisted"));
        }
    }

    @Test
    void noAofDoesNotCreatePersistenceFile() throws Exception {
        Path aof = directory.resolve("disabled.aof");
        try (RunningServer running = start("--no-aof", "--aof-file", aof.toString());
                Client client = Client.connect(running.server.port())) {
            assertEquals(new SimpleString("OK"), client.send("SET", "key", "value"));
        }
        assertTrue(java.nio.file.Files.notExists(aof));
    }

    private static RunningServer start(String... extraOptions) throws IOException {
        List<String> options = new ArrayList<>(List.of("--port", "0"));
        options.addAll(List.of(extraOptions));
        Server server = new Server(Config.parse(options.toArray(String[]::new)), new TestClock());
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread thread = new Thread(() -> {
            try {
                server.start();
            } catch (IOException exception) {
                failure.set(exception);
            }
        }, "respect-integration-server");
        thread.setDaemon(true);
        thread.start();
        return new RunningServer(server, thread, failure);
    }

    private static byte[] command(String... arguments) {
        return WRITER.encodeCommand(List.of(arguments).stream().map(ServerIntegrationTest::bytes).toList());
    }

    private static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            output.writeBytes(part);
        }
        return output.toByteArray();
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] ascii(String value) {
        return value.getBytes(StandardCharsets.US_ASCII);
    }

    private static final class TestClock implements Clock {
        @Override
        public long millis() {
            return 10_000;
        }
    }

    private static final class RunningServer implements AutoCloseable {
        private final Server server;
        private final Thread thread;
        private final AtomicReference<Throwable> failure;

        private RunningServer(Server server, Thread thread, AtomicReference<Throwable> failure) {
            this.server = server;
            this.thread = thread;
            this.failure = failure;
        }

        @Override
        public void close() throws Exception {
            server.close();
            thread.join(5000);
            assertFalse(thread.isAlive());
            Throwable thrown = failure.get();
            if (thrown != null) {
                throw new AssertionError("Server failed", thrown);
            }
        }
    }

    private static final class Client implements AutoCloseable {
        private final Socket socket;
        private final ReplyParser parser = new ReplyParser();

        private Client(Socket socket) throws IOException {
            this.socket = socket;
            socket.setSoTimeout(10_000);
        }

        static Client connect(int port) throws IOException {
            return new Client(new Socket(InetAddress.getLoopbackAddress(), port));
        }

        RespValue send(String... arguments) throws IOException {
            sendRaw(command(arguments));
            return readReply().orElseThrow();
        }

        List<RespValue> sendBatch(byte[] request, int replies) throws IOException {
            sendRaw(request);
            List<RespValue> values = new ArrayList<>(replies);
            for (int i = 0; i < replies; i++) {
                values.add(readReply().orElseThrow());
            }
            return values;
        }

        void sendRaw(byte[] request) throws IOException {
            socket.getOutputStream().write(request);
            socket.getOutputStream().flush();
        }

        Optional<RespValue> readReply() throws IOException {
            byte[] chunk = new byte[8192];
            while (true) {
                Optional<RespValue> parsed = parser.next();
                if (parsed.isPresent()) {
                    return parsed;
                }
                int count = socket.getInputStream().read(chunk);
                if (count < 0) {
                    return Optional.empty();
                }
                parser.feed(java.util.Arrays.copyOf(chunk, count));
            }
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }
}
