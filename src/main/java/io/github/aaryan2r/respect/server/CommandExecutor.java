package io.github.aaryan2r.respect.server;

import io.github.aaryan2r.respect.command.Command;
import io.github.aaryan2r.respect.command.CommandContext;
import io.github.aaryan2r.respect.command.CommandRegistry;
import io.github.aaryan2r.respect.command.CommandResult;
import io.github.aaryan2r.respect.error.CommandException;
import io.github.aaryan2r.respect.error.PersistenceException;
import io.github.aaryan2r.respect.protocol.ErrorReply;
import io.github.aaryan2r.respect.persistence.AofWriter;
import io.github.aaryan2r.respect.store.Store;
import io.github.aaryan2r.respect.util.Clock;
import io.github.aaryan2r.respect.util.ServerMetrics;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class CommandExecutor implements AutoCloseable {
    private static final Logger LOGGER = Logger.getLogger(CommandExecutor.class.getName());
    private final CommandRegistry registry;
    private final Store store;
    private final Clock clock;
    private final ServerMetrics metrics;
    private final boolean aofEnabled;
    private final String fsyncPolicy;
    private final ExecutorService executor;
    private final Consumer<PersistenceException> persistenceFailureHandler;
    private volatile AofWriter aofWriter;

    public CommandExecutor(
            CommandRegistry registry,
            Store store,
            Clock clock,
            ServerMetrics metrics,
            boolean aofEnabled,
            String fsyncPolicy,
            Consumer<PersistenceException> persistenceFailureHandler) {
        this.registry = Objects.requireNonNull(registry, "registry");
        this.store = Objects.requireNonNull(store, "store");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.metrics = Objects.requireNonNull(metrics, "metrics");
        this.aofEnabled = aofEnabled;
        this.fsyncPolicy = Objects.requireNonNull(fsyncPolicy, "fsyncPolicy");
        this.persistenceFailureHandler = Objects.requireNonNull(
                persistenceFailureHandler, "persistenceFailureHandler");
        this.executor = Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "respect-command-executor");
            thread.setDaemon(false);
            return thread;
        });
    }

    public CompletableFuture<CommandResult> submit(List<byte[]> arguments) {
        List<byte[]> copied = arguments.stream().map(byte[]::clone).toList();
        CompletableFuture<CommandResult> future = new CompletableFuture<>();
        executor.execute(() -> {
            try {
                CommandResult result = execute(copied, false);
                metrics.commandProcessed();
                future.complete(result);
            } catch (PersistenceException exception) {
                metrics.commandProcessed();
                future.completeExceptionally(exception);
                persistenceFailureHandler.accept(exception);
            } catch (RuntimeException exception) {
                LOGGER.log(Level.SEVERE, "Unexpected command execution failure", exception);
                metrics.commandProcessed();
                future.complete(CommandResult.readOnly(new ErrorReply("ERR internal error")));
            }
        });
        return future;
    }

    public CompletableFuture<CommandResult> replay(List<byte[]> arguments) {
        List<byte[]> copied = arguments.stream().map(byte[]::clone).toList();
        CompletableFuture<CommandResult> future = new CompletableFuture<>();
        executor.execute(() -> {
            try {
                future.complete(execute(copied, true));
            } catch (RuntimeException exception) {
                future.completeExceptionally(exception);
            }
        });
        return future;
    }

    public void setAofWriter(AofWriter aofWriter) {
        if (this.aofWriter != null) {
            throw new IllegalStateException("AOF writer is already configured");
        }
        this.aofWriter = aofWriter;
    }

    public CompletableFuture<Integer> sweepExpired() {
        CompletableFuture<Integer> future = new CompletableFuture<>();
        executor.execute(() -> {
            try {
                future.complete(store.sweep(clock.millis()));
            } catch (RuntimeException exception) {
                future.completeExceptionally(exception);
            }
        });
        return future;
    }

    private CommandResult execute(List<byte[]> arguments, boolean replaying) {
        if (arguments.isEmpty()) {
            return CommandResult.readOnly(new ErrorReply("ERR empty command"));
        }
        String name = new String(arguments.get(0), StandardCharsets.UTF_8);
        Command command = registry.lookup(name);
        if (command == null) {
            return CommandResult.readOnly(new ErrorReply(unknownCommandError(name, arguments)));
        }
        try {
            command.validateArity(arguments.size());
            CommandResult result = command.execute(new CommandContext(store, clock, metrics,
                    replaying, aofEnabled, fsyncPolicy, "1.0.0"), arguments);
            AofWriter writer = aofWriter;
            if (!replaying && aofEnabled && command.isWrite()
                    && !result.aofRecords().isEmpty() && writer != null) {
                writer.append(result.aofRecords());
            }
            return result;
        } catch (CommandException exception) {
            return CommandResult.readOnly(new ErrorReply("ERR " + exception.getMessage()));
        }
    }

    private static String unknownCommandError(String name, List<byte[]> arguments) {
        StringBuilder message = new StringBuilder("ERR unknown command '")
                .append(name.toLowerCase(Locale.ROOT))
                .append("', with args beginning with:");
        int shown = Math.min(arguments.size() - 1, 4);
        for (int i = 1; i <= shown; i++) {
            String value = new String(arguments.get(i), StandardCharsets.UTF_8);
            if (value.length() > 32) {
                value = value.substring(0, 32);
            }
            message.append(" '").append(value.replace("'", "\\'")).append("'");
        }
        return message.toString();
    }

    @Override
    public void close() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(10, TimeUnit.SECONDS)) {
                executor.shutdownNow();
                if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                    LOGGER.warning("Command executor did not stop");
                }
            }
        } catch (InterruptedException exception) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
