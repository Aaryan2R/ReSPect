package io.github.aaryan2r.respect.server;

import io.github.aaryan2r.respect.app.Config;
import io.github.aaryan2r.respect.command.CommandRegistry;
import io.github.aaryan2r.respect.error.PersistenceException;
import io.github.aaryan2r.respect.persistence.AofFlusher;
import io.github.aaryan2r.respect.persistence.AofReplayer;
import io.github.aaryan2r.respect.persistence.AofWriter;
import io.github.aaryan2r.respect.persistence.FsyncPolicy;
import io.github.aaryan2r.respect.protocol.RespWriter;
import io.github.aaryan2r.respect.store.Store;
import io.github.aaryan2r.respect.util.Clock;
import io.github.aaryan2r.respect.util.ServerMetrics;
import io.github.aaryan2r.respect.util.SystemClock;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

public final class Server implements AutoCloseable {
    private static final Logger LOGGER = Logger.getLogger(Server.class.getName());
    private final Config config;
    private final ServerSocket serverSocket;
    private final AofWriter aofWriter;
    private final AofFlusher aofFlusher;
    private final ExecutorService clientExecutor;
    private final ScheduledExecutorService expiryScheduler;
    private final AtomicInteger activeClients = new AtomicInteger();
    private final ServerMetrics metrics;
    private final CommandExecutor commandExecutor;
    private final Object lifecycleLock = new Object();
    private volatile boolean running = true;
    private boolean started;

    public Server(Config config) throws IOException {
        this(config, new SystemClock());
    }

    public Server(Config config, Clock clock) throws IOException {
        this.config = config;
        InetAddress bindAddress = InetAddress.getByName(config.bind());
        metrics = new ServerMetrics(clock);
        CommandExecutor executor = new CommandExecutor(CommandRegistry.standard(), new Store(), clock,
                metrics, config.aofEnabled(), config.fsyncPolicy(), this::persistenceFailure);
        AofWriter writer = null;
        ServerSocket boundSocket = null;
        try {
            if (config.aofEnabled()) {
                new AofReplayer().replay(config.aofFile(), executor);
                writer = new AofWriter(config.aofFile(), FsyncPolicy.parse(config.fsyncPolicy()));
                executor.setAofWriter(writer);
            }
            boundSocket = new ServerSocket();
            boundSocket.setReuseAddress(true);
            boundSocket.bind(new InetSocketAddress(bindAddress, config.port()), config.maxClients());
        } catch (IOException | RuntimeException exception) {
            if (boundSocket != null) {
                try {
                    boundSocket.close();
                } catch (IOException closeFailure) {
                    exception.addSuppressed(closeFailure);
                }
            }
            if (writer != null) {
                try {
                    writer.close();
                } catch (RuntimeException closeFailure) {
                    exception.addSuppressed(closeFailure);
                }
            }
            executor.close();
            throw exception;
        }
        serverSocket = boundSocket;
        commandExecutor = executor;
        aofWriter = writer;
        aofFlusher = writer != null && FsyncPolicy.parse(config.fsyncPolicy()) == FsyncPolicy.EVERYSEC
                ? new AofFlusher(writer, this::persistenceFailure)
                : null;
        clientExecutor = Executors.newVirtualThreadPerTaskExecutor();
        expiryScheduler = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "respect-expiry-sweeper");
            thread.setDaemon(true);
            return thread;
        });
    }

    public int port() {
        return serverSocket.getLocalPort();
    }

    public void start() throws IOException {
        synchronized (lifecycleLock) {
            if (!running) {
                return;
            }
            if (started) {
                throw new IllegalStateException("server is already running");
            }
            started = true;
            expiryScheduler.scheduleAtFixedRate(commandExecutor::sweepExpired, 1, 1, TimeUnit.SECONDS);
            if (aofFlusher != null) {
                aofFlusher.start();
            }
        }
        LOGGER.info(() -> "ReSPect listening on " + config.bind() + ":" + port());
        while (running) {
            try {
                Socket socket = serverSocket.accept();
                if (activeClients.incrementAndGet() > config.maxClients()) {
                    activeClients.decrementAndGet();
                    reject(socket);
                    continue;
                }
                ClientHandler handler = new ClientHandler(socket, commandExecutor, metrics);
                handler.connected();
                clientExecutor.submit(() -> {
                    try {
                        handler.run();
                    } finally {
                        handler.disconnected();
                        activeClients.decrementAndGet();
                    }
                });
            } catch (SocketException exception) {
                if (running) {
                    throw exception;
                }
            }
        }
    }

    private void persistenceFailure(PersistenceException exception) {
        LOGGER.severe("AOF failure is fatal; stopping the server: " + exception.getMessage());
        synchronized (lifecycleLock) {
            running = false;
        }
        try {
            serverSocket.close();
        } catch (IOException closeFailure) {
            exception.addSuppressed(closeFailure);
        }
    }

    private static void reject(Socket socket) {
        try (socket) {
            socket.getOutputStream().write(new RespWriter().writeError("ERR max number of clients reached"));
            socket.getOutputStream().flush();
        } catch (IOException exception) {
            LOGGER.fine("Could not reject excess client connection: " + exception.getMessage());
        }
    }

    @Override
    public void close() {
        synchronized (lifecycleLock) {
            running = false;
        }
        try {
            serverSocket.close();
        } catch (IOException exception) {
            LOGGER.warning("Error closing server socket: " + exception.getMessage());
        }
        expiryScheduler.shutdownNow();
        clientExecutor.shutdown();
        try {
            if (!clientExecutor.awaitTermination(10, TimeUnit.SECONDS)) {
                clientExecutor.shutdownNow();
                if (!clientExecutor.awaitTermination(5, TimeUnit.SECONDS)) {
                    LOGGER.warning("Client handlers did not stop");
                }
            }
        } catch (InterruptedException exception) {
            clientExecutor.shutdownNow();
            Thread.currentThread().interrupt();
        }
        commandExecutor.close();
        if (aofFlusher != null) {
            aofFlusher.close();
        }
        if (aofWriter != null) {
            aofWriter.close();
        }
    }
}
