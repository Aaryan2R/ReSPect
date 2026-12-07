package io.github.aaryan2r.respect.persistence;

import io.github.aaryan2r.respect.error.PersistenceException;
import io.github.aaryan2r.respect.protocol.RespWriter;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantLock;

public final class AofWriter implements AutoCloseable {
    private final Path path;
    private final FsyncPolicy policy;
    private final FileChannel channel;
    private final RespWriter writer = new RespWriter();
    private final ReentrantLock lock = new ReentrantLock();
    private boolean dirty;
    private boolean closed;

    public AofWriter(Path path, FsyncPolicy policy) throws IOException {
        this.path = Objects.requireNonNull(path, "path").toAbsolutePath().normalize();
        this.policy = Objects.requireNonNull(policy, "policy");
        Path parent = this.path.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        channel = FileChannel.open(this.path,
                StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.APPEND);
    }

    public void append(List<List<byte[]>> records) {
        if (records.isEmpty()) {
            return;
        }
        lock.lock();
        try {
            ensureOpen();
            for (List<byte[]> record : records) {
                ByteBuffer buffer = ByteBuffer.wrap(writer.encodeCommand(record));
                while (buffer.hasRemaining()) {
                    channel.write(buffer);
                }
            }
            if (policy == FsyncPolicy.ALWAYS) {
                channel.force(false);
            } else if (policy == FsyncPolicy.EVERYSEC) {
                dirty = true;
            }
        } catch (IOException exception) {
            throw new PersistenceException("could not append to AOF file " + path, exception);
        } finally {
            lock.unlock();
        }
    }

    public void flushIfDirty() {
        lock.lock();
        try {
            ensureOpen();
            if (dirty) {
                channel.force(false);
                dirty = false;
            }
        } catch (IOException exception) {
            throw new PersistenceException("could not flush AOF file " + path, exception);
        } finally {
            lock.unlock();
        }
    }

    public Path path() {
        return path;
    }

    @Override
    public void close() {
        lock.lock();
        try {
            if (closed) {
                return;
            }
            IOException failure = null;
            try {
                channel.force(false);
            } catch (IOException exception) {
                failure = exception;
            }
            try {
                channel.close();
            } catch (IOException exception) {
                if (failure == null) {
                    failure = exception;
                } else {
                    failure.addSuppressed(exception);
                }
            }
            closed = true;
            dirty = false;
            if (failure != null) {
                throw new PersistenceException("could not close AOF file " + path, failure);
            }
        } finally {
            lock.unlock();
        }
    }

    private void ensureOpen() {
        if (closed) {
            throw new PersistenceException("AOF writer is closed");
        }
    }
}
