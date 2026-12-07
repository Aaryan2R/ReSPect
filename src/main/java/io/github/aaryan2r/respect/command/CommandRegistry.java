package io.github.aaryan2r.respect.command;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

public final class CommandRegistry {
    private final Map<String, Command> commands = new HashMap<>();

    public static CommandRegistry standard() {
        CommandRegistry registry = new CommandRegistry();
        registry.register(new PingCommand());
        registry.register(new EchoCommand());
        registry.register(new QuitCommand());
        registry.register(new CommandCommand());
        registry.register(new HelloCommand());
        registry.register(new InfoCommand());
        registry.register(new SetCommand());
        registry.register(new GetCommand());
        registry.register(new DelCommand());
        registry.register(new ExistsCommand());
        registry.register(new IncrCommand(1));
        registry.register(new IncrCommand(-1));
        registry.register(new ExpireCommand());
        registry.register(new PexpireAtCommand());
        registry.register(new TtlCommand());
        registry.register(new PersistCommand());
        registry.register(new DbSizeCommand());
        registry.register(new FlushDbCommand());
        return registry;
    }

    public void register(Command command) {
        Objects.requireNonNull(command, "command");
        String key = normalize(command.name());
        if (commands.putIfAbsent(key, command) != null) {
            throw new IllegalArgumentException("command already registered: " + key);
        }
    }

    public Command lookup(String name) {
        return commands.get(normalize(name));
    }

    public int size() {
        return commands.size();
    }

    private static String normalize(String name) {
        return Objects.requireNonNull(name, "name").toUpperCase(Locale.ROOT);
    }
}
