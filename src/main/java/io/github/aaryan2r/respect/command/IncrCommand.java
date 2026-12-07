package io.github.aaryan2r.respect.command;

import io.github.aaryan2r.respect.error.CommandException;
import io.github.aaryan2r.respect.protocol.IntegerReply;
import io.github.aaryan2r.respect.store.StringValue;
import io.github.aaryan2r.respect.store.Value;
import java.util.List;

public final class IncrCommand extends Command {
    private final long delta;

    public IncrCommand(long delta) {
        if (delta != 1 && delta != -1) {
            throw new IllegalArgumentException("delta must be 1 or -1");
        }
        this.delta = delta;
    }

    @Override
    public String name() {
        return delta > 0 ? "INCR" : "DECR";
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
        String key = CommandSupport.text(arguments.get(1));
        long now = context.clock().millis();
        Value current = context.store().get(key, now);
        long value = current == null ? 0 : CommandSupport.parseLong(((StringValue) current).bytes());
        long updated;
        try {
            updated = Math.addExact(value, delta);
        } catch (ArithmeticException exception) {
            throw new CommandException("increment or decrement would overflow", exception);
        }
        context.store().setPreservingExpiry(key,
                new StringValue(CommandSupport.bytes(Long.toString(updated))), now);
        return CommandResult.write(new IntegerReply(updated),
                CommandSupport.aofRecord(name(), arguments.get(1)));
    }
}
