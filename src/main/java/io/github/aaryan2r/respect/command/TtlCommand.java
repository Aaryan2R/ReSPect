package io.github.aaryan2r.respect.command;

import io.github.aaryan2r.respect.protocol.IntegerReply;
import java.util.List;

public final class TtlCommand extends Command {
    @Override
    public String name() {
        return "TTL";
    }

    @Override
    public int arity() {
        return 2;
    }

    @Override
    public CommandResult execute(CommandContext context, List<byte[]> arguments) {
        long ttl = context.store().ttlSeconds(
                CommandSupport.text(arguments.get(1)), context.clock().millis());
        return CommandResult.readOnly(new IntegerReply(ttl));
    }
}
