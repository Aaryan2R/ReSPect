package io.github.aaryan2r.respect.command;

import io.github.aaryan2r.respect.protocol.RespValue;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public record CommandResult(RespValue reply, List<List<byte[]>> aofRecords, boolean closeConnection) {
    public CommandResult {
        Objects.requireNonNull(reply, "reply");
        List<List<byte[]>> copiedRecords = new ArrayList<>(aofRecords.size());
        for (List<byte[]> record : aofRecords) {
            copiedRecords.add(record.stream().map(byte[]::clone).toList());
        }
        aofRecords = List.copyOf(copiedRecords);
    }

    public static CommandResult readOnly(RespValue reply) {
        return new CommandResult(reply, List.of(), false);
    }

    public static CommandResult write(RespValue reply, List<List<byte[]>> aofRecords) {
        return new CommandResult(reply, aofRecords, false);
    }

    public static CommandResult close(RespValue reply) {
        return new CommandResult(reply, List.of(), true);
    }
}
