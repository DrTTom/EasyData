package de.tautenhahn.easydata;

import de.tautenhahn.easydata.engine.AccessibleData;
import de.tautenhahn.easydata.resolvers.EasyTagFactory;
import de.tautenhahn.easydata.resolvers.ResolverFactory;
import de.tautenhahn.easydata.tokenizer.Token;
import de.tautenhahn.easydata.tokenizer.Tokenizer;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.util.Scanner;


/**
 * Entry class into template expansion.
 *
 * @author TT
 */
public class DataIntoTemplate {

    private final AccessibleData data;

    private ResolverFactory factory;

    private final char opening;

    private final char closing;

    private final char marker;


    /**
     * Creates an instance filled with some data.
     *
     * @param data    data to insert
     * @param opening first character of the tag
     * @param marker  character to recognize the special tags by.
     * @param closing last character of the tag
     */
    public DataIntoTemplate(AccessibleData data, char opening, char marker, char closing) {
        this.data = data;
        this.opening = opening;
        this.closing = closing;
        this.marker = marker;
        resetFactory();
        data.clearReplacements();
    }

    /**
     * Re-create resolver factory so that only default tags are supported. More precisely, all tags defined
     * by @DEFINE are forgotten.
     */
    public final void resetFactory() {
        factory = new EasyTagFactory(opening, marker, closing);
    }

    /**
     * Returns the resolver factory so that client may add own resolvers.
     *
     * @return resolver factory
     */
    public ResolverFactory getFactory() {
        return factory;
    }

    /**
     * Reads input and expands all the special tags using data.
     *
     * @param template input test containing special tags
     * @param output   where the output is written to.
     * @throws IOException in case of streaming problems
     */
    public void fillData(Reader template, Writer output) throws IOException {
        try (Scanner scanner = new Scanner(template); LimitedWriter limitedOutput = new LimitedWriter(output)) {
            try {
                for (Tokenizer tokens = new Tokenizer(scanner, opening, marker, closing); tokens.hasNext(); ) {
                    Token start = tokens.next();
                    factory.getResolver(start, tokens).resolve(start, data, limitedOutput);
                }
            } catch (RuntimeException e) // NOPMD will be thrown again
            {
                IOException readFailure = scanner.ioException();
                if (readFailure != null) {
                    readFailure.addSuppressed(e);
                    throw readFailure;
                }
                throw e;
            }
            if (scanner.ioException() != null) {
                throw scanner.ioException();
            }
        }
    }

    /**
     * Limits the number of characters written to the delegate writer and also limits the time spent writing. This
     * is to avoid a DoS attack.
     */
    private static final class LimitedWriter extends Writer {
        private static final long MAX_CHARS = 100_000_000L;
        private static final long MAX_MILLIS = 10_000_000_000L; // 10 seconds

        private final Writer delegate;
        private long charCount;
        private final long deadLineNanos = System.nanoTime() + MAX_MILLIS;

        LimitedWriter(Writer delegate) {
            this.delegate = delegate;
        }

        @Override
        public void write(char[] chars, int offset, int length) throws IOException {
            if (System.nanoTime() >= deadLineNanos) {
                throw new IOException("Template expansion timeout");
            }
            charCount += length;
            if (charCount > MAX_CHARS) {
                throw new IOException("Template output limit exceeded");
            }
            delegate.write(chars, offset, length);
        }

        @Override
        public void flush() throws IOException {
            delegate.flush();
        }

        @Override
        public void close() {
            // not closing on purpose, the client who provided the delegate decides when to close it
        }
    }
}
