package io.github.aaryan2r.respect.command;

import io.github.aaryan2r.respect.protocol.BulkString;
import java.util.List;

public final class EchoCommand extends Command {
    @Override
    public String name() {
        return "ECHO";
    }

    @Override
    public int arity() {
        return 2;
    }

    @Override
    public CommandResult execute(CommandContext context, List<byte[]> arguments) {
        return CommandResult.readOnly(new BulkString(arguments.get(1)));
    }
}
