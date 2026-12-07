package io.github.aaryan2r.respect.error;

import java.util.Locale;

public final class WrongArityException extends CommandException {
    public WrongArityException(String commandName) {
        super("wrong number of arguments for '" + commandName.toLowerCase(Locale.ROOT) + "' command");
    }
}
