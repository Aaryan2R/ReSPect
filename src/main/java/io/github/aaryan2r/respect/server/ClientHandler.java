package io.github.aaryan2r.respect.server;

import io.github.aaryan2r.respect.command.CommandResult;
import io.github.aaryan2r.respect.error.ProtocolException;
import io.github.aaryan2r.respect.protocol.RequestParser;
import io.github.aaryan2r.respect.protocol.RespWriter;
import io.github.aaryan2r.respect.util.ServerMetrics;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class ClientHandler implements Runnable {
    private static final Logger LOGGER = Logger.getLogger(ClientHandler.class.getName());
    private static final AtomicLong SESSION_IDS = new AtomicLong();
    private final Socket socket;
    private final CommandExecutor commandExecutor;
    private final ServerMetrics metrics;
    private final RespWriter writer = new RespWriter();

    public ClientHandler(Socket socket, CommandExecutor commandExecutor, ServerMetrics metrics) {
        this.socket = socket;
        this.commandExecutor = commandExecutor;
        this.metrics = metrics;
    }

    @Override
    public void run() {
        ClientSession session = new ClientSession(SESSION_IDS.incrementAndGet(), socket.getRemoteSocketAddress());
        RequestParser parser = new RequestParser();
        byte[] input = new byte[8192];
        try (socket;
                InputStream in = socket.getInputStream();
                OutputStream out = socket.getOutputStream()) {
            int count;
            while ((count = in.read(input)) != -1) {
                parser.feed(input, 0, count);
                Batch batch = processAvailable(parser);
                if (batch.bytes().length > 0) {
                    out.write(batch.bytes());
                    out.flush();
                }
                if (batch.closeConnection()) {
                    return;
                }
            }
        } catch (ProtocolException exception) {
            writeProtocolError(exception);
        } catch (IOException exception) {
            LOGGER.log(Level.FINE, "Client connection ended: " + session.remoteAddress(), exception);
        } catch (ExecutionException exception) {
            LOGGER.log(Level.WARNING, "Command execution failed for client " + session.id(), exception.getCause());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    private Batch processAvailable(RequestParser parser) throws InterruptedException, ExecutionException {
        ByteArrayOutputStream replies = new ByteArrayOutputStream();
        boolean closeConnection = false;
        while (true) {
            Optional<List<byte[]>> parsed;
            try {
                parsed = parser.next();
            } catch (ProtocolException exception) {
                replies.writeBytes(writer.writeError("ERR Protocol error: " + exception.getMessage()));
                closeConnection = true;
                break;
            }
            if (parsed.isEmpty()) {
                break;
            }
            List<byte[]> arguments = parsed.get();
            if (arguments.isEmpty()) {
                continue;
            }
            CommandResult result = commandExecutor.submit(arguments).get();
            replies.writeBytes(writer.write(result.reply()));
            if (result.closeConnection()) {
                closeConnection = true;
                break;
            }
        }
        return new Batch(replies.toByteArray(), closeConnection);
    }

    private void writeProtocolError(ProtocolException exception) {
        try {
            socket.getOutputStream().write(writer.writeError("ERR Protocol error: " + exception.getMessage()));
            socket.getOutputStream().flush();
        } catch (IOException writeFailure) {
            LOGGER.log(Level.FINE, "Could not write protocol error reply", writeFailure);
        }
    }

    public void connected() {
        metrics.clientConnected();
    }

    public void disconnected() {
        metrics.clientDisconnected();
    }

    private record Batch(byte[] bytes, boolean closeConnection) {
    }
}
