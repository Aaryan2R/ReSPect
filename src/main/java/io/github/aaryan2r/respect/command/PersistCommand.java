package io.github.aaryan2r.respect.command;

import io.github.aaryan2r.respect.protocol.IntegerReply;
import java.util.List;

public final class PersistCommand extends Command {
    @Override
    public String name() {
        return "PERSIST";
    }

    @Override
    public int arity() {
        return 2;
    }

    @Override
    public boolean isWrite() {
        return true;
    }

    @Override
    public CommandResult execute(CommandContext context, List<byte[]> arguments) {
        boolean persisted = context.store().persist(
                CommandSupport.text(arguments.get(1)), context.clock().millis());
        if (!persisted) {
            return CommandResult.readOnly(new IntegerReply(0));
        }
        return CommandResult.write(new IntegerReply(1),
                CommandSupport.aofRecord(name(), arguments.get(1)));
    }
}
