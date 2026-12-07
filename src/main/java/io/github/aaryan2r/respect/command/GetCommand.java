package io.github.aaryan2r.respect.command;

import io.github.aaryan2r.respect.protocol.BulkString;
import io.github.aaryan2r.respect.store.StringValue;
import io.github.aaryan2r.respect.store.Value;
import java.util.List;

public final class GetCommand extends Command {
    @Override
    public String name() {
        return "GET";
    }

    @Override
    public int arity() {
        return 2;
    }

    @Override
    public CommandResult execute(CommandContext context, List<byte[]> arguments) {
        Value value = context.store().get(CommandSupport.text(arguments.get(1)), context.clock().millis());
        return CommandResult.readOnly(value == null
                ? new BulkString(null)
                : new BulkString(((StringValue) value).bytes()));
    }
}
