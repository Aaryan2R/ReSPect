package io.github.aaryan2r.respect.command;

import io.github.aaryan2r.respect.error.WrongArityException;
import java.util.List;
import java.util.Locale;

public abstract class Command {
    public abstract String name();

    public abstract int arity();

    public boolean isWrite() {
        return false;
    }

    public abstract CommandResult execute(CommandContext context, List<byte[]> arguments);

    public int minArity() {
        return arity() >= 0 ? arity() : -arity();
    }

    public int maxArity() {
        return arity() >= 0 ? arity() : Integer.MAX_VALUE;
    }

    public final void validateArity(int count) {
        if (count < minArity() || count > maxArity()) {
            throw new WrongArityException(name().toLowerCase(Locale.ROOT));
        }
    }
}
