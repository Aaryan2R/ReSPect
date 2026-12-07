package io.github.aaryan2r.respect.command;

import io.github.aaryan2r.respect.protocol.ArrayReply;
import java.util.List;

public final class CommandCommand extends Command {
    @Override
    public String name() {
        return "COMMAND";
    }

    @Override
    public int arity() {
        return 0;
    }

    @Override
    public int minArity() {
        return 0;
    }

    @Override
    public int maxArity() {
        return Integer.MAX_VALUE;
    }

    @Override
    public CommandResult execute(CommandContext context, List<byte[]> arguments) {
        return CommandResult.readOnly(new ArrayReply(List.of()));
    }
}
