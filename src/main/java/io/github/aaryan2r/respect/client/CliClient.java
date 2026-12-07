package io.github.aaryan2r.respect.client;

import io.github.aaryan2r.respect.protocol.ReplyParser;
import io.github.aaryan2r.respect.protocol.RespValue;
import io.github.aaryan2r.respect.protocol.RespWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

public final class CliClient implements AutoCloseable {
    private static final int CONNECT_TIMEOUT_MILLIS = 2_000;
    private final Socket socket;
    private final InputStream input;
    private final OutputStream output;
    private final RespWriter writer = new RespWriter();
    private final ReplyParser parser = new ReplyParser();

    public CliClient(String host, int port) throws IOException {
        Socket connection = new Socket();
        try {
            connection.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MILLIS);
            socket = connection;
            input = connection.getInputStream();
            output = connection.getOutputStream();
        } catch (IOException exception) {
            try {
                connection.close();
            } catch (IOException closeException) {
                exception.addSuppressed(closeException);
            }
            throw exception;
        }
    }

    public RespValue execute(List<String> arguments) throws IOException {
        if (arguments.isEmpty()) {
            throw new IllegalArgumentException("command cannot be empty");
        }
        List<byte[]> encoded = arguments.stream()
                .map(argument -> argument.getBytes(StandardCharsets.UTF_8))
                .toList();
        output.write(writer.encodeCommand(encoded));
        output.flush();
        return readReply();
    }

    private RespValue readReply() throws IOException {
        byte[] buffer = new byte[8192];
        while (true) {
            Optional<RespValue> reply = parser.next();
            if (reply.isPresent()) {
                return reply.orElseThrow();
            }
            int count = input.read(buffer);
            if (count < 0) {
                throw new IOException("server closed the connection before sending a reply");
            }
            parser.feed(count == buffer.length ? buffer : java.util.Arrays.copyOf(buffer, count));
        }
    }

    @Override
    public void close() throws IOException {
        socket.close();
    }
}
