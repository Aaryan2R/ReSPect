package io.github.aaryan2r.respect.persistence;

import io.github.aaryan2r.respect.error.PersistenceException;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class AofFlusher implements AutoCloseable {
    private static final Logger LOGGER = Logger.getLogger(AofFlusher.class.getName());
    private final AofWriter writer;
    private final Consumer<PersistenceException> failureHandler;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "respect-aof-flusher");
        thread.setDaemon(true);
        return thread;
    });
    private boolean started;

    public AofFlusher(AofWriter writer, Consumer<PersistenceException> failureHandler) {
        this.writer = Objects.requireNonNull(writer, "writer");
        this.failureHandler = Objects.requireNonNull(failureHandler, "failureHandler");
    }

    public synchronized void start() {
        if (started) {
            return;
        }
        started = true;
        scheduler.scheduleAtFixedRate(() -> {
            try {
                writer.flushIfDirty();
            } catch (PersistenceException exception) {
                LOGGER.log(Level.SEVERE, "AOF background flush failed", exception);
                failureHandler.accept(exception);
                scheduler.shutdown();
            }
        }, 1, 1, TimeUnit.SECONDS);
    }

    @Override
    public void close() {
        scheduler.shutdownNow();
        try {
            if (!scheduler.awaitTermination(5, TimeUnit.SECONDS)) {
                LOGGER.warning("AOF flusher did not stop");
            }
        } catch (InterruptedException exception) {
            scheduler.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
