package io.github.aaryan2r.respect.app;

import io.github.aaryan2r.respect.client.CliClient;
import io.github.aaryan2r.respect.client.CliTokenizer;
import io.github.aaryan2r.respect.client.ReplyPrinter;
import io.github.aaryan2r.respect.protocol.RespValue;
import io.github.aaryan2r.respect.server.Server;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.logging.LogManager;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class Main {
    private static final String VERSION = "1.0.0";
    private static final Logger LOGGER = Logger.getLogger(Main.class.getName());

    private Main() {
    }

    public static void main(String[] args) {
        int exitCode = run(args);
        if (exitCode != 0) {
            System.exit(exitCode);
        }
    }

    static int run(String[] args) {
        Config config;
        try {
            config = Config.parse(args);
        } catch (IllegalArgumentException exception) {
            System.err.println("Error: " + exception.getMessage());
            System.err.println(usage());
            return 2;
        }

        if (config.help()) {
            System.out.println(usage());
            return 0;
        }
        if (config.version()) {
            System.out.println("ReSPect " + VERSION);
            return 0;
        }

        LogManager.getLogManager().getLogger("").setLevel(config.logLevel());
        if (config.cli()) {
            return runCli(config);
        }
        try (Server server = new Server(config)) {
            Thread shutdownHook = new Thread(server::close, "respect-shutdown");
            Runtime.getRuntime().addShutdownHook(shutdownHook);
            try {
                server.start();
            } finally {
                try {
                    Runtime.getRuntime().removeShutdownHook(shutdownHook);
                } catch (IllegalStateException ignored) {
                    // The JVM is already shutting down.
                }
            }
            return 0;
        } catch (IOException exception) {
            LOGGER.log(Level.SEVERE, "Could not start ReSPect: " + exception.getMessage(), exception);
            return 1;
        }
    }

    private static int runCli(Config config) {
        boolean pretty = System.console() != null;
        CliClient connection;
        try {
            connection = new CliClient(config.host(), config.port());
        } catch (IOException exception) {
            System.err.println("Could not connect to " + config.host() + ":" + config.port()
                    + ": " + exception.getMessage());
            return 1;
        }
        try (CliClient client = connection) {
            if (!config.command().isEmpty()) {
                return executeAndPrint(client, config.command(), pretty);
            }
            if (pretty) {
                return runInteractive(client, config.host(), config.port(), System.console());
            }
            return runPiped(client);
        } catch (IOException exception) {
            System.err.println("CLI I/O error: " + exception.getMessage());
            return 1;
        }
    }

    private static int runInteractive(CliClient client, String host, int port, java.io.Console console)
            throws IOException {
        int exitCode = 0;
        while (true) {
            String line = console.readLine("%s:%d> ", host, port);
            if (line == null) {
                return exitCode;
            }
            if (line.isBlank() || line.stripLeading().startsWith("#")) {
                continue;
            }
            try {
                List<String> command = CliTokenizer.tokenize(line);
                if (!command.isEmpty()) {
                    exitCode |= executeAndPrint(client, command, true);
                    if (isQuit(command)) {
                        return exitCode;
                    }
                }
            } catch (IllegalArgumentException exception) {
                System.err.println("ERR " + exception.getMessage());
                exitCode = 1;
            } catch (IOException exception) {
                System.err.println("Connection error: " + exception.getMessage());
                return 1;
            }
        }
    }

    private static int runPiped(CliClient client) throws IOException {
        int exitCode = 0;
        try (BufferedReader input = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = input.readLine()) != null) {
                if (line.isBlank() || line.stripLeading().startsWith("#")) {
                    continue;
                }
                try {
                    List<String> command = CliTokenizer.tokenize(line);
                    if (!command.isEmpty()) {
                        exitCode |= executeAndPrint(client, command, false);
                        if (isQuit(command)) {
                            return exitCode;
                        }
                    }
                } catch (IllegalArgumentException exception) {
                    System.err.println("ERR " + exception.getMessage());
                    exitCode = 1;
                } catch (IOException exception) {
                    System.err.println("Connection error: " + exception.getMessage());
                    return 1;
                }
            }
        }
        return exitCode;
    }

    private static int executeAndPrint(CliClient client, List<String> command, boolean pretty) throws IOException {
        RespValue reply = client.execute(command);
        return ReplyPrinter.print(reply, System.out, pretty) ? 1 : 0;
    }

    private static boolean isQuit(List<String> command) {
        return !command.isEmpty() && command.getFirst().equalsIgnoreCase("QUIT");
    }

    private static String usage() {
        return """
                Usage: java -jar respect.jar [server options]
                       java -jar respect.jar --cli [--host host] [--port port] [command args...]
                Server options:
                  --port port          TCP port (default: 6380)
                  --bind address      Bind address (default: 127.0.0.1)
                  --aof-file path     Append-only file (default: data/respect.aof)
                  --fsync policy      always, everysec, or no (default: everysec)
                  --no-aof            Disable persistence
                  --max-clients n     Maximum connected clients (default: 1000)
                  --log-level level   SEVERE, WARNING, INFO, or FINE
                  --help              Show this help
                  --version           Show version
                """;
    }
}
