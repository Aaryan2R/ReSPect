package io.github.aaryan2r.respect.command;

import io.github.aaryan2r.respect.protocol.IntegerReply;
import java.util.List;

public final class ExistsCommand extends Command {
    @Override
    public String name() {
        return "EXISTS";
    }

    @Override
    public int arity() {
        return -2;
    }

    @Override
    public CommandResult execute(CommandContext context, List<byte[]> arguments) {
        long now = context.clock().millis();
        int count = 0;
        for (int i = 1; i < arguments.size(); i++) {
            if (context.store().get(CommandSupport.text(arguments.get(i)), now) != null) {
                count++;
            }
        }
        return CommandResult.readOnly(new IntegerReply(count));
    }
}
