package io.github.aaryan2r.respect.command;

import io.github.aaryan2r.respect.protocol.SimpleString;
import java.util.List;

public final class QuitCommand extends Command {
    @Override
    public String name() {
        return "QUIT";
    }

    @Override
    public int arity() {
        return 1;
    }

    @Override
    public CommandResult execute(CommandContext context, List<byte[]> arguments) {
        return CommandResult.close(new SimpleString("OK"));
    }
}
