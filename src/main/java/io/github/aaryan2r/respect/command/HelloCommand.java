package io.github.aaryan2r.respect.command;

import io.github.aaryan2r.respect.protocol.ErrorReply;
import java.util.List;

public final class HelloCommand extends Command {
    @Override
    public String name() {
        return "HELLO";
    }

    @Override
    public int arity() {
        return -1;
    }

    @Override
    public CommandResult execute(CommandContext context, List<byte[]> arguments) {
        String suffix = arguments.size() > 1
                ? " '" + CommandSupport.text(arguments.get(1)) + "'"
                : "";
        return CommandResult.readOnly(new ErrorReply(
                "ERR unknown command 'hello', with args beginning with:" + suffix));
    }
}
