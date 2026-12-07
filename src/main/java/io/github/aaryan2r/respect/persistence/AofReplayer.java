package io.github.aaryan2r.respect.persistence;

import io.github.aaryan2r.respect.error.PersistenceException;
import io.github.aaryan2r.respect.error.ProtocolException;
import io.github.aaryan2r.respect.protocol.ErrorReply;
import io.github.aaryan2r.respect.protocol.RequestParser;
import io.github.aaryan2r.respect.server.CommandExecutor;
import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.logging.Logger;

public final class AofReplayer {
    private static final Logger LOGGER = Logger.getLogger(AofReplayer.class.getName());

    public long replay(Path path, CommandExecutor executor) {
        if (!Files.exists(path)) {
            return 0;
        }
        RequestParser parser = new RequestParser();
        byte[] chunk = new byte[8192];
        long replayed = 0;
        long incompleteOffset = -1;
        try (InputStream input = Files.newInputStream(path)) {
            int count;
            while ((count = input.read(chunk)) != -1) {
                parser.feed(chunk, 0, count);
                replayed += executeCompleteCommands(parser, executor);
            }
            if (parser.hasPendingBytes()) {
                incompleteOffset = parser.consumedBytes();
            }
        } catch (ProtocolException exception) {
            throw new PersistenceException(
                    "AOF corruption at byte offset " + parser.consumedBytes(), exception);
        } catch (IOException exception) {
            throw new PersistenceException("could not replay AOF file " + path, exception);
        }
        if (incompleteOffset >= 0) {
            try {
                long originalSize = Files.size(path);
                try (FileChannel channel = FileChannel.open(path, StandardOpenOption.WRITE)) {
                    channel.truncate(incompleteOffset);
                }
                LOGGER.warning("Truncated " + (originalSize - incompleteOffset)
                        + " incomplete AOF bytes at offset " + incompleteOffset);
            } catch (IOException exception) {
                throw new PersistenceException("could not repair incomplete AOF tail " + path, exception);
            }
        }
        return replayed;
    }

    private long executeCompleteCommands(RequestParser parser, CommandExecutor executor) {
        long count = 0;
        while (true) {
            Optional<List<byte[]>> next = parser.next();
            if (next.isEmpty()) {
                return count;
            }
            List<byte[]> arguments = next.get();
            if (arguments.isEmpty()) {
                continue;
            }
            try {
                var result = executor.replay(arguments).get();
                if (result.reply() instanceof ErrorReply error) {
                    LOGGER.warning("Skipping AOF command that failed during replay: " + error.message());
                } else {
                    count++;
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new PersistenceException("AOF replay was interrupted", exception);
            } catch (ExecutionException exception) {
                throw new PersistenceException("AOF command failed during replay", exception.getCause());
            }
        }
    }
}
