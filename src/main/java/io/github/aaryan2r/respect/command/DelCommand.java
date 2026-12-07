package io.github.aaryan2r.respect.command;

import io.github.aaryan2r.respect.protocol.IntegerReply;
import java.util.ArrayList;
import java.util.List;

public final class DelCommand extends Command {
    @Override
    public String name() {
        return "DEL";
    }

    @Override
    public int arity() {
        return -2;
    }

    @Override
    public boolean isWrite() {
        return true;
    }

    @Override
    public CommandResult execute(CommandContext context, List<byte[]> arguments) {
        long now = context.clock().millis();
        int deleted = 0;
        List<byte[]> deletedKeys = new ArrayList<>();
        for (int i = 1; i < arguments.size(); i++) {
            String key = CommandSupport.text(arguments.get(i));
            if (context.store().delete(key, now)) {
                deleted++;
                deletedKeys.add(arguments.get(i).clone());
            }
        }
        if (deleted == 0) {
            return CommandResult.readOnly(new IntegerReply(0));
        }
        List<byte[]> record = new ArrayList<>(deletedKeys.size() + 1);
        record.add(CommandSupport.bytes("DEL"));
        record.addAll(deletedKeys);
        return CommandResult.write(new IntegerReply(deleted), List.of(List.copyOf(record)));
    }
}
