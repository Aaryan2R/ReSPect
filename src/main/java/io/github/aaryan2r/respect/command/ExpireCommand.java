package io.github.aaryan2r.respect.command;

import io.github.aaryan2r.respect.error.CommandException;
import io.github.aaryan2r.respect.protocol.IntegerReply;
import java.util.List;

public final class ExpireCommand extends Command {
    @Override
    public String name() {
        return "EXPIRE";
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
        long seconds = CommandSupport.parseLong(arguments.get(2));
        if (context.store().get(key, now) == null) {
            return CommandResult.readOnly(new IntegerReply(0));
        }
        if (seconds <= 0) {
            context.store().delete(key, now);
            return CommandResult.write(new IntegerReply(1),
                    CommandSupport.aofRecord("DEL", arguments.get(1)));
        }
        long deadline;
        try {
            deadline = Math.addExact(now, Math.multiplyExact(seconds, 1000));
        } catch (ArithmeticException exception) {
            throw new CommandException("value is not an integer or out of range", exception);
        }
        context.store().setExpireAt(key, deadline, now);
        return CommandResult.write(new IntegerReply(1),
                CommandSupport.aofRecord("PEXPIREAT", arguments.get(1),
                        CommandSupport.bytes(Long.toString(deadline))));
    }
}
