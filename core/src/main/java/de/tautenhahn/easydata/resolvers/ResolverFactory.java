package de.tautenhahn.easydata.resolvers;

import de.tautenhahn.easydata.tokenizer.Token;

import java.util.Iterator;
import java.util.function.BiFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


/**
 * Just to avoid a cyclic dependency.
 *
 * @author TT
 */
public interface ResolverFactory
{

  /**
   * Returns a resolver suitable for given token.
   *
   * @param startToken opening token to get resolver for
   * @param remaining contains next tokens which may relate to the current tag.
   * @return matching resolver
   */
  Resolver getResolver(Token startToken, Iterator<Token> remaining);

  /**
   * Registers a further resolver.
   *
   * @param pattern to recognize the tag by
   * @param createResolver function to create the resolver
   */
  void register(Pattern pattern, BiFunction<Matcher, Iterator<Token>, Resolver> createResolver);

  /**
   * @param name tag content
   * @return tag including braces and marker
   */
  String nameToTag(String name);
}
