package io.github.aaryan2r.respect.client;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.aaryan2r.respect.protocol.RespValue;
import io.github.aaryan2r.respect.protocol.RespWriter;
import io.github.aaryan2r.respect.protocol.SimpleString;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class CliClientTest {
    @Test
    void sendsRespCommandAndParsesReply() throws Exception {
        try (ServerSocket server = new ServerSocket(0);
                var executor = Executors.newSingleThreadExecutor()) {
            var response = executor.submit(() -> {
                try (var socket = server.accept()) {
                    byte[] request = socket.getInputStream().readNBytes(14);
                    assertArrayEquals(new RespWriter().encodeCommand(List.of(bytes("PING"))), request);
                    socket.getOutputStream().write("+PONG\r\n".getBytes(StandardCharsets.US_ASCII));
                    socket.getOutputStream().flush();
                    return null;
                }
            });

            try (CliClient client = new CliClient("127.0.0.1", server.getLocalPort())) {
                RespValue reply = client.execute(List.of("PING"));
                assertEquals(new SimpleString("PONG"), reply);
            }
            response.get();
        }
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }
}
