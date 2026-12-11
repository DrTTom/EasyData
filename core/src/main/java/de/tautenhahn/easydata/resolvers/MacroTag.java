package de.tautenhahn.easydata.resolvers;

import de.tautenhahn.easydata.engine.AccessibleData;
import de.tautenhahn.easydata.engine.ResolverException;
import de.tautenhahn.easydata.tokenizer.Token;

import java.io.IOException;
import java.io.Writer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


/**
 * Resolver to apply a pre-defined macro.
 *
 * @author TT
 */
public class MacroTag implements Resolver {
    public static final int MAX_MACRO_RECURSION_DEPTH = 64;

    private static final ThreadLocal<Integer> MACRO_DEPTH = ThreadLocal.withInitial(() -> 0);

    private final Map<Token, Resolver> content;

    private final Pattern pattern;

    private final List<String> paramNames;

    MacroTag(String name, List<String> paramNames, Map<Token, Resolver> content) {
        this.paramNames = paramNames;
        this.content = content;
        StringBuffer regex = new StringBuffer(name);
        paramNames.forEach(n -> regex.append(" +([^ ]+)"));
        this.pattern = Pattern.compile(regex.toString());
    }

    @Override
    public void resolve(Token start, AccessibleData data, Writer output) throws IOException {
        int depth = getAndIncreaseDepth(start);
        List<String> definedParams = new ArrayList<>();
        try {
            String str = start.content();
            Matcher m = pattern.matcher(str.substring(2, str.length() - 1).trim());
            if (!m.matches()) {
                throw new IllegalArgumentException("Unsupported token '" + str + "'");
            }
            for (int i = 0; i < paramNames.size(); i++) {
                final Object value = data.get(m.group(i + 1));
                if (value == null) {
                    throw new ResolverException("parameter value " + m.group(i + 1) + " undefined");
                }
                data.define(paramNames.get(i), value);
                definedParams.add(paramNames.get(i));
            }
            for (Entry<Token, Resolver> entry : content.entrySet()) {
                entry.getValue().resolve(entry.getKey(), data, output);
            }
        } catch (ResolverException e) { // NOPMD want to add location
            e.addLocation(start);
            throw e;
        } finally {
            definedParams.forEach(data::undefine);
            resetDepth(depth);
        }
    }

    private static int getAndIncreaseDepth(Token start) {
        int depth = MACRO_DEPTH.get();
        if (depth >= MAX_MACRO_RECURSION_DEPTH) {
            throw new ResolverException("maximum macro recursion depth of "
                    + MAX_MACRO_RECURSION_DEPTH + " exceeded").addLocation(start);
        }
        MACRO_DEPTH.set(depth + 1);
        return depth;
    }

    private static void resetDepth(int depth) {
        MACRO_DEPTH.set(depth);
        if (depth == 0) {
            MACRO_DEPTH.remove();
        }
    }

    /**
     * @return the pattern to recognize this tag by, contains name and correct number of groups for parameters.
     */
    public Pattern getPattern() {
        return pattern;
    }
}
