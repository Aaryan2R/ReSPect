package io.github.aaryan2r.respect.command;

import io.github.aaryan2r.respect.error.CommandException;
import io.github.aaryan2r.respect.error.SyntaxException;
import io.github.aaryan2r.respect.protocol.BulkString;
import io.github.aaryan2r.respect.protocol.SimpleString;
import io.github.aaryan2r.respect.store.StringValue;
import java.util.ArrayList;
import java.util.List;

public final class SetCommand extends Command {
    @Override
    public String name() {
        return "SET";
    }

    @Override
    public int arity() {
        return -3;
    }

    @Override
    public boolean isWrite() {
        return true;
    }

    @Override
    public CommandResult execute(CommandContext context, List<byte[]> arguments) {
        String key = CommandSupport.text(arguments.get(1));
        byte[] value = arguments.get(2).clone();
        boolean nx = false;
        boolean xx = false;
        Long expireAtMillis = null;
        boolean expirySpecified = false;
        long now = context.clock().millis();

        for (int i = 3; i < arguments.size(); i++) {
            String option = CommandSupport.option(arguments.get(i));
            switch (option) {
                case "NX" -> {
                    if (nx) {
                        throw new SyntaxException();
                    }
                    nx = true;
                }
                case "XX" -> {
                    if (xx) {
                        throw new SyntaxException();
                    }
                    xx = true;
                }
                case "EX", "PX", "PXAT" -> {
                    if (expirySpecified || i + 1 >= arguments.size()) {
                        throw new SyntaxException();
                    }
                    expirySpecified = true;
                    long duration = CommandSupport.parseLong(arguments.get(++i));
                    if (!option.equals("PXAT") && duration <= 0) {
                        throw new CommandException("invalid expire time in 'set' command");
                    }
                    if (option.equals("PXAT")) {
                        expireAtMillis = duration;
                    } else {
                        try {
                            long durationMillis = option.equals("EX")
                                    ? Math.multiplyExact(duration, 1000)
                                    : duration;
                            expireAtMillis = Math.addExact(now, durationMillis);
                        } catch (ArithmeticException exception) {
                            throw new CommandException("invalid expire time in 'set' command", exception);
                        }
                    }
                }
                default -> throw new SyntaxException();
            }
        }
        if (nx && xx) {
            throw new SyntaxException();
        }

        boolean exists = context.store().get(key, now) != null;
        if ((nx && exists) || (xx && !exists)) {
            return CommandResult.readOnly(new BulkString(null));
        }
        StringValue storedValue = new StringValue(value);
        if (expireAtMillis == null) {
            context.store().set(key, storedValue);
        } else {
            context.store().set(key, storedValue, expireAtMillis);
        }

        List<List<byte[]>> records = new ArrayList<>();
        if (expireAtMillis == null) {
            records.add(CommandSupport.arguments("SET", arguments, 1, 2));
        } else {
            records.add(List.of(CommandSupport.bytes("SET"), arguments.get(1).clone(),
                    arguments.get(2).clone(), CommandSupport.bytes("PXAT"),
                    CommandSupport.bytes(Long.toString(expireAtMillis))));
        }
        return CommandResult.write(new SimpleString("OK"), records);
    }
}
