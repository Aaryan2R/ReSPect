package io.github.aaryan2r.respect.command;

import io.github.aaryan2r.respect.protocol.BulkString;
import java.util.List;

public final class InfoCommand extends Command {
    @Override
    public String name() {
        return "INFO";
    }

    @Override
    public int arity() {
        return 1;
    }

    @Override
    public CommandResult execute(CommandContext context, List<byte[]> arguments) {
        long now = context.clock().millis();
        String info = "# Server\r\n"
                + "respect_version:" + context.version() + "\r\n"
                + "uptime_in_seconds:" + context.metrics().uptimeSeconds(now) + "\r\n"
                + "# Clients\r\n"
                + "connected_clients:" + context.metrics().connectedClients() + "\r\n"
                + "# Stats\r\n"
                + "total_commands_processed:" + context.metrics().totalCommandsProcessed() + "\r\n"
                + "# Keyspace\r\n"
                + "keys:" + context.store().size(now) + "\r\n"
                + "# Persistence\r\n"
                + "aof_enabled:" + (context.aofEnabled() ? 1 : 0) + "\r\n"
                + "aof_fsync_policy:" + context.fsyncPolicy() + "\r\n";
        return CommandResult.readOnly(new BulkString(CommandSupport.bytes(info)));
    }
}
