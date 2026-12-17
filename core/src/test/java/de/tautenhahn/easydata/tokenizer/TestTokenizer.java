package de.tautenhahn.easydata.tokenizer;

import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Makes sure the tokenizer works OK
 */
class TestTokenizer {

    @Test
    void preservesNewlinesAsTokensAndTracksPositions() {
        try (Scanner scanner = new Scanner("\nfirst\r\n\n[@=value]\n")) {
            Tokenizer tokenizer = new Tokenizer(scanner, '[', '@', ']');
            List<Token> tokens = new ArrayList<>();
            tokenizer.forEachRemaining(tokens::add);

            assertThat(tokens).containsExactly(
                    new Token("\n", 1, 0),
                    new Token("first\r", 2, 0),
                    new Token("\n", 2, 6),
                    new Token("\n", 3, 0),
                    new Token("[@=value]", 4, 0),
                    new Token("\n", 4, 9));
        }
    }

    @Test
    void doesNotAddNewlineAtEndOfInput() {
        try (Scanner scanner = new Scanner("first\nlast")) {
            Tokenizer tokenizer = new Tokenizer(scanner, '[', '@', ']');
            List<Token> tokens = new ArrayList<>();
            tokenizer.forEachRemaining(tokens::add);

            assertThat(tokens).containsExactly(
                    new Token("first", 1, 0),
                    new Token("\n", 1, 5),
                    new Token("last", 2, 0));
        }
    }
}
