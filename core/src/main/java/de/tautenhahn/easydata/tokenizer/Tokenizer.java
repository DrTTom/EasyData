package de.tautenhahn.easydata.tokenizer;

import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.Scanner;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


/**
 * Whatever input we want to understand has first to be split into handy chunks, every recognized element into
 * one separate token. Rest of the content may be in any parts but these should not be too big. <br>
 * Why do I not use a stream? Object streams are bad at iterating things, they tend to create new Spliterator
 * objects at each non-trivial manipulation. An old-fashioned Iterator can be passed between consumers much
 * more elegantly.
 *
 * @author TT
 */
public final class Tokenizer implements Iterator<Token> {

    private static final int MAX_TOKEN_LENGTH = 10_000 ;
    private final Scanner data;

    private Matcher pending;

    private int row = 1;

    private int column;

    private int pendingColumn;

    private boolean previousWasNewline;

    private final Pattern pattern;

    private static final Pattern INPUT_PART = Pattern.compile("\n|[^\n]+");

    /**
     * Creates instance.
     *
     * @param data    scanner providing the template contents
     * @param opening character opening a special tag
     * @param marker  a second character to open the special tag
     * @param closing character terminating a special tag
     */
    public Tokenizer(Scanner data, char opening, char marker, char closing) {
        this.data = data;
        String open = RegexHelper.mask(opening);
        String close = RegexHelper.mask(closing);
        String mmarker = RegexHelper.mask(marker);
        String regexTag = open + mmarker + "(([^" + open + close + "]|(" + open + "[^" + mmarker + "].*?" + close
                + "))*)" + close;
        pattern = Pattern.compile("([^" + open + "]+)|(" + regexTag + ")|(" + open + ")", Pattern.DOTALL);
        pending = getMatcher();
    }

    @Override
    public boolean hasNext() {
        return pending != null;
    }

    @Override
    public Token next() {
        if (pending == null) {
            throw new NoSuchElementException();
        }
        Token result = new Token(pending.group(0), row, pendingColumn + pending.start());
        if (!pending.find()) {
            pending = getMatcher();
        }
        return result;
    }

    private Matcher getMatcher() {
        if (previousWasNewline) {
            row++;
            column = 0;
        }
        String part = data.findWithinHorizon(INPUT_PART, MAX_TOKEN_LENGTH);
        if (part != null) {
            pendingColumn = column;
            previousWasNewline = "\n".equals(part);
            column += part.length();
            Matcher result = pattern.matcher(part);
            if (!result.find()) {
                throw new IllegalArgumentException("Pattern should always match something: " + pattern);
            }
            return result;
        }
        return null;
    }
}
