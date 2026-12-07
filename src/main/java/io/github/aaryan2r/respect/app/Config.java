package io.github.aaryan2r.respect.app;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.logging.Level;

public record Config(
        String bind,
        int port,
        Path aofFile,
        String fsyncPolicy,
        boolean aofEnabled,
        int maxClients,
        Level logLevel,
        boolean cli,
        String host,
        List<String> command,
        boolean help,
        boolean version) {

    public Config {
        command = List.copyOf(command);
    }

    public static Config parse(String[] args) {
        String bind = "127.0.0.1";
        int port = 6380;
        Path aofFile = Path.of("data", "respect.aof");
        String fsyncPolicy = "everysec";
        boolean aofEnabled = true;
        int maxClients = 1000;
        Level logLevel = Level.INFO;
        boolean cli = false;
        String host = "127.0.0.1";
        boolean help = false;
        boolean version = false;
        List<String> command = new ArrayList<>();

        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            switch (arg) {
                case "--help" -> help = true;
                case "--version" -> version = true;
                case "--cli" -> cli = true;
                case "--no-aof" -> aofEnabled = false;
                case "--port" -> {
                    String value = requireValue(args, ++i, arg);
                    port = parseInteger(value, arg);
                    if (port < 0 || port > 65535) {
                        throw new IllegalArgumentException("--port must be between 0 and 65535");
                    }
                }
                case "--bind" -> bind = requireValue(args, ++i, arg);
                case "--aof-file" -> aofFile = Path.of(requireValue(args, ++i, arg));
                case "--fsync" -> {
                    fsyncPolicy = requireValue(args, ++i, arg).toLowerCase(Locale.ROOT);
                    if (!List.of("always", "everysec", "no").contains(fsyncPolicy)) {
                        throw new IllegalArgumentException("--fsync must be one of: always, everysec, no");
                    }
                }
                case "--max-clients" -> {
                    String value = requireValue(args, ++i, arg);
                    maxClients = parseInteger(value, arg);
                    if (maxClients < 1) {
                        throw new IllegalArgumentException("--max-clients must be greater than zero");
                    }
                }
                case "--log-level" -> {
                    String value = requireValue(args, ++i, arg);
                    try {
                        logLevel = Level.parse(value.toUpperCase(Locale.ROOT));
                    } catch (IllegalArgumentException exception) {
                        throw new IllegalArgumentException(
                                "--log-level must be one of: SEVERE, WARNING, INFO, FINE", exception);
                    }
                }
                case "--host" -> host = requireValue(args, ++i, arg);
                default -> {
                    if (!cli || arg.startsWith("--")) {
                        throw new IllegalArgumentException("unknown option: " + arg);
                    }
                    for (int j = i; j < args.length; j++) {
                        command.add(args[j]);
                    }
                    i = args.length;
                }
            }
        }

        return new Config(bind, port, aofFile, fsyncPolicy, aofEnabled, maxClients,
                logLevel, cli, host, command, help, version);
    }

    private static String requireValue(String[] args, int index, String option) {
        if (index >= args.length || args[index].startsWith("--")) {
            throw new IllegalArgumentException("missing value for " + option);
        }
        return args[index];
    }

    private static int parseInteger(String value, String option) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(option + " must be an integer", exception);
        }
    }
}
