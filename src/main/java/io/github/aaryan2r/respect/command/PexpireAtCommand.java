package io.github.aaryan2r.respect.command;

import io.github.aaryan2r.respect.protocol.IntegerReply;
import java.util.List;

public final class PexpireAtCommand extends Command {
    @Override
    public String name() {
        return "PEXPIREAT";
    }

    @Override
    public int arity() {
        return 3;
    }

    @Override
    public boolean isWrite() {
        return true;
    }

    @Override
    public CommandResult execute(CommandContext context, List<byte[]> arguments) {
        String key = CommandSupport.text(arguments.get(1));
        long now = context.clock().millis();
        long deadline = CommandSupport.parseLong(arguments.get(2));
        if (context.store().get(key, now) == null) {
            return CommandResult.readOnly(new IntegerReply(0));
        }
        context.store().setExpireAt(key, deadline, now);
        List<List<byte[]>> records = deadline <= now
                ? CommandSupport.aofRecord("DEL", arguments.get(1))
                : CommandSupport.aofRecord("PEXPIREAT", arguments.get(1), arguments.get(2));
        return CommandResult.write(new IntegerReply(1), records);
    }
}
