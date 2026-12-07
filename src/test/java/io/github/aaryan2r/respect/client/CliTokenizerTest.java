package io.github.aaryan2r.respect.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;

class CliTokenizerTest {
    @Test
    void tokenizesQuotedEscapedAndEmptyArguments() {
        assertEquals(List.of("SET", "hello world", "it's fine", "a b", ""),
                CliTokenizer.tokenize("SET \"hello world\" 'it\\'s fine' a\\ b \"\""));
    }

    @Test
    void rejectsUnterminatedQuotesAndTrailingEscape() {
        assertEquals("unterminated quoted string",
                assertThrows(IllegalArgumentException.class,
                        () -> CliTokenizer.tokenize("SET key \"value")).getMessage());
        assertEquals("trailing escape character",
                assertThrows(IllegalArgumentException.class,
                        () -> CliTokenizer.tokenize("SET key value\\")).getMessage());
    }
}
