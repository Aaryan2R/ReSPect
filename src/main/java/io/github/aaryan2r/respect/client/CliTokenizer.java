package io.github.aaryan2r.respect.client;

import java.util.ArrayList;
import java.util.List;

public final class CliTokenizer {
    private CliTokenizer() {
    }

    public static List<String> tokenize(String line) {
        List<String> arguments = new ArrayList<>();
        StringBuilder argument = new StringBuilder();
        char quote = 0;
        boolean started = false;
        boolean escaped = false;

        for (int i = 0; i < line.length(); i++) {
            char current = line.charAt(i);
            if (escaped) {
                argument.append(current);
                escaped = false;
                started = true;
            } else if (current == '\\') {
                escaped = true;
                started = true;
            } else if (quote != 0) {
                if (current == quote) {
                    quote = 0;
                } else {
                    argument.append(current);
                }
            } else if (current == '"' || current == '\'') {
                quote = current;
                started = true;
            } else if (Character.isWhitespace(current)) {
                if (started) {
                    arguments.add(argument.toString());
                    argument.setLength(0);
                    started = false;
                }
            } else {
                argument.append(current);
                started = true;
            }
        }

        if (escaped) {
            throw new IllegalArgumentException("trailing escape character");
        }
        if (quote != 0) {
            throw new IllegalArgumentException("unterminated quoted string");
        }
        if (started) {
            arguments.add(argument.toString());
        }
        return List.copyOf(arguments);
    }
}
