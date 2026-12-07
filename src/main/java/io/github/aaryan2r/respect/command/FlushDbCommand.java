package io.github.aaryan2r.respect.command;

import io.github.aaryan2r.respect.error.SyntaxException;
import io.github.aaryan2r.respect.protocol.SimpleString;
import java.util.List;
import java.util.Locale;

public final class FlushDbCommand extends Command {
    @Override
    public String name() {
        return "FLUSHDB";
    }

    @Override
    public int arity() {
        return -1;
    }

    @Override
    public int maxArity() {
        return 2;
    }

    @Override
    public boolean isWrite() {
        return true;
    }

    @Override
    public CommandResult execute(CommandContext context, List<byte[]> arguments) {
        if (arguments.size() == 2) {
            String option = new String(arguments.get(1), java.nio.charset.StandardCharsets.UTF_8)
                    .toUpperCase(Locale.ROOT);
            if (!option.equals("ASYNC") && !option.equals("SYNC")) {
                throw new SyntaxException();
            }
        }
        context.store().clear();
        return CommandResult.write(new SimpleString("OK"),
                CommandSupport.aofRecord(name()));
    }
}
