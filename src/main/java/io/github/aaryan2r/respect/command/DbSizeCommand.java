package io.github.aaryan2r.respect.command;

import io.github.aaryan2r.respect.protocol.IntegerReply;
import java.util.List;

public final class DbSizeCommand extends Command {
    @Override
    public String name() {
        return "DBSIZE";
    }

    @Override
    public int arity() {
        return 1;
    }

    @Override
    public CommandResult execute(CommandContext context, List<byte[]> arguments) {
        return CommandResult.readOnly(new IntegerReply(context.store().size(context.clock().millis())));
    }
}
