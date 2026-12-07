package io.github.aaryan2r.respect.command;

import io.github.aaryan2r.respect.protocol.BulkString;
import io.github.aaryan2r.respect.protocol.RespValue;
import io.github.aaryan2r.respect.protocol.SimpleString;
import java.util.List;

public final class PingCommand extends Command {
    @Override
    public String name() {
        return "PING";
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
    public CommandResult execute(CommandContext context, List<byte[]> arguments) {
        RespValue reply = arguments.size() == 1
                ? new SimpleString("PONG")
                : new BulkString(arguments.get(1));
        return CommandResult.readOnly(reply);
    }
}
