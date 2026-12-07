package io.github.aaryan2r.respect.command;

import io.github.aaryan2r.respect.error.NotAnIntegerException;
import io.github.aaryan2r.respect.error.SyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class CommandSupport {
    private CommandSupport() {
    }

    static String text(byte[] bytes) {
        return new String(bytes, StandardCharsets.UTF_8);
    }

    static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    static String option(byte[] bytes) {
        return text(bytes).toUpperCase(Locale.ROOT);
    }

    static long parseLong(byte[] bytes) {
        String value = text(bytes);
        if (value.isEmpty()) {
            throw new NotAnIntegerException();
        }
        int digitStart = value.charAt(0) == '-' ? 1 : 0;
        if (digitStart == value.length()) {
            throw new NotAnIntegerException();
        }
        for (int i = digitStart; i < value.length(); i++) {
            if (value.charAt(i) < '0' || value.charAt(i) > '9') {
                throw new NotAnIntegerException();
            }
        }
        try {
            long parsed = Long.parseLong(value);
            if (!Long.toString(parsed).equals(value)) {
                throw new NotAnIntegerException();
            }
            return parsed;
        } catch (NumberFormatException exception) {
            throw new NotAnIntegerException();
        }
    }

    static List<List<byte[]>> aofRecord(String command, byte[]... arguments) {
        List<byte[]> record = new ArrayList<>(arguments.length + 1);
        record.add(bytes(command));
        for (byte[] argument : arguments) {
            record.add(argument.clone());
        }
        return List.of(List.copyOf(record));
    }

    static List<byte[]> arguments(String command, List<byte[]> arguments, int... indexes) {
        List<byte[]> selected = new ArrayList<>(indexes.length + 1);
        selected.add(bytes(command));
        for (int index : indexes) {
            selected.add(arguments.get(index).clone());
        }
        return List.copyOf(selected);
    }

    static SyntaxException syntaxError() {
        return new SyntaxException();
    }
}
