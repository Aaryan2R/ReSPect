package io.github.aaryan2r.respect.client;

import io.github.aaryan2r.respect.protocol.ArrayReply;
import io.github.aaryan2r.respect.protocol.BulkString;
import io.github.aaryan2r.respect.protocol.ErrorReply;
import io.github.aaryan2r.respect.protocol.IntegerReply;
import io.github.aaryan2r.respect.protocol.RespValue;
import io.github.aaryan2r.respect.protocol.SimpleString;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

public final class ReplyPrinter {
    private ReplyPrinter() {
    }

    public static boolean print(RespValue reply, PrintStream output, boolean pretty) {
        return print(reply, output, pretty, 0, -1);
    }

    private static boolean print(RespValue reply, PrintStream output, boolean pretty, int depth, int index) {
        if (pretty && index >= 0) {
            if (reply instanceof ArrayReply) {
                output.print("  ".repeat(Math.max(0, depth - 1)) + (index + 1) + ")");
                output.println();
            } else {
                output.print("  ".repeat(Math.max(0, depth - 1)) + (index + 1) + ") ");
            }
        }
        if (reply instanceof SimpleString simple) {
            output.println(simple.value());
            return false;
        }
        if (reply instanceof ErrorReply error) {
            output.println((pretty ? "(error) " : "") + error.message());
            return true;
        }
        if (reply instanceof IntegerReply integer) {
            output.println((pretty ? "(integer) " : "") + integer.value());
            return false;
        }
        if (reply instanceof BulkString bulk) {
            byte[] value = bulk.value();
            if (value == null) {
                output.println(pretty ? "(nil)" : "");
            } else if (pretty) {
                output.println(quote(new String(value, StandardCharsets.UTF_8)));
            } else {
                output.write(value, 0, value.length);
                output.println();
            }
            return false;
        }
        if (reply instanceof ArrayReply array) {
            if (array.values() == null) {
                output.println(pretty ? "(nil)" : "");
                return false;
            }
            if (array.values().isEmpty()) {
                output.println(pretty ? "(empty array)" : "");
                return false;
            }
            boolean hadError = false;
            for (int i = 0; i < array.values().size(); i++) {
                hadError |= print(array.values().get(i), output, pretty, depth + 1, pretty ? i : -1);
            }
            return hadError;
        }
        throw new IllegalArgumentException("unsupported RESP value: " + reply.getClass().getName());
    }

    private static String quote(String value) {
        StringBuilder quoted = new StringBuilder(value.length() + 2).append('"');
        for (int i = 0; i < value.length(); i++) {
            char current = value.charAt(i);
            switch (current) {
                case '"' -> quoted.append("\\\"");
                case '\\' -> quoted.append("\\\\");
                case '\n' -> quoted.append("\\n");
                case '\r' -> quoted.append("\\r");
                case '\t' -> quoted.append("\\t");
                default -> {
                    if (Character.isISOControl(current)) {
                        quoted.append(String.format("\\u%04x", (int) current));
                    } else {
                        quoted.append(current);
                    }
                }
            }
        }
        return quoted.append('"').toString();
    }
}
