package de.tautenhahn.easydata;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;

import de.tautenhahn.easydata.engine.AccessibleData;
import de.tautenhahn.easydata.engine.ResolverException;
import de.tautenhahn.easydata.resolvers.MacroTag;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;


/**
 * Creating some kind of document by inserting data into an appropriate template is a recurring task. There
 * are many implementations, for instance XSLT for XML, luatex for LaTeX, lots of frameworks for HTML. <br>
 * Just how much functionality do we need to create a useful document? What do we have to assume about the
 * target language? How complicated will it get?<br>
 * This is a simple example which targets creation of arbitrary documents using data from a JSON file.
 *
 * @author TT
 */
class TestDataIntoTemplate {

    /**
     * Because there is no assumption made about the target document, we need to mark our special syntax with at
     * least one character which must be freely chosen in order not to interfere with the target syntax. Think
     * about further configurable characters.
     */
    private static final char MARKER = '@';

    private static AccessibleData exampleData;

    /**
     * Provides some data to create documents with.
     *
     * @throws IOException in case of streaming problems
     */
    @BeforeAll
    static void provideData() throws IOException {
        exampleData = DataTestHelper.getData("/data.json");
    }

    /**
     * Template and document should be ideally handled streaming. First task is to expand some placeholder
     * addressing a single data value. For sake of simplicity, we treat a lists as maps with keys "0", "1" and
     * so on. <br>
     * Introduce the [@=...] tag here.
     *
     * @throws IOException in case of streaming problems
     */
    @Test
    void insertSingleValues() throws IOException {
        String result = doExpand("[@=Name] wohnt in [@=Address.City].");
        assertThat(result).isEqualTo("Horst wohnt in Wolkenkuckuksheim.");
        result = doExpand("Erstes Hobby ist [@=Hobbys.0].");
        assertThat(result).isEqualTo("Erstes Hobby ist Tanzen.");
    }

    /**
     * To freely access data, we need to use one expression to qualify another one. Use ${...} to de-reference
     * inside an expression. Do not worry about mixing up syntax, we are inside a marked tag here.
     *
     * @throws IOException in case of streaming problems
     */
    @Test
    void useReference() throws IOException {
        String result = doExpand("Sein liebstes Hobby ist [@=Hobbys.${index}].");
        assertThat(result).isEqualTo("Sein liebstes Hobby ist Feuerschlucken.");
    }

    /**
     * Need an iteration, in best case over keys and values of a map (or array treated as map). Furthermore,
     * check whether nested tags work.<br>
     * Introducing tags [@FOR :] [@DELIM] [@END]
     *
     * @throws IOException in case of streaming problems
     */
    @Test
    void repeatElements() throws IOException {
        String result = doExpand("Seine Freunde sind [@FOR name:friends.keys][@=name][@DELIM], [@END].\n");
        assertThat(result).isEqualTo("Seine Freunde sind Emil, Oskar, Heinz, Franz.\n");

        result = doExpand("Die wohnen in [@FOR friend:friends.values][@=friend.city][@DELIM], [@END].");
        assertThat(result).isEqualTo("Die wohnen in Gera, Rom, Berlin, Berlin.");

        result = doExpand("Sein liebstes Hobby ist [@FOR h:Hobbys.keys][@IF h==index][@=Hobbys.${h}][@END][@END].\n");
        assertThat(result).isEqualTo("Sein liebstes Hobby ist Feuerschlucken.\n");
    }

    /**
     * Need conditional parts. What kind of conditions do we need? At least an "==" operator is needed, assume
     * there are value literals supported as well. <br>
     * Introducing tags [@IF ==] [@ELSE] [@END]
     *
     * @throws IOException in case of streaming problems
     */
    @Test
    void conditional() throws IOException {
        String result = doExpand("[@IF index==\"2\"]Index ist 2.[@ELSE]Index ist anders.[@END]");
        assertThat(result).isEqualTo("Index ist 2.");
        result = doExpand("Es ist [@IF Name==\"Franz\"][@ELSE]nicht [@END]Franz.");
        assertThat(result).isEqualTo("Es ist nicht Franz.");

        result = doExpand("Der Exot ist [@FOR name:friends.keys][@IF friends.${name}.city==\"Rom\"][@=name][@END][@END].");
        assertThat(result).isEqualTo("Der Exot ist Oskar.");
    }

    /**
     * We do not want many IF-statements asking x!=null, x!=0 or x!="". For these cases, a shorthand is provided.
     *
     * @throws IOException unexpected
     */
    @Test
    void conditionalWithoutOperator() throws IOException {
        for (String value : new String[]{"\"\"", "noSuchValue", "0", "false"}) {
            assertThat(doExpand(String.format("[@IF %s]present[@ELSE]missing[@END]", value)))
                    .as("value: " + value).isEqualTo("missing");
        }
        for (String value : new String[]{"\"something\"", "index", "1", "true"}) {
            assertThat(doExpand(String.format("[@IF %s]present[@ELSE]missing[@END]", value)))
                    .as("value: " + value).isEqualTo("present");
        }
    }

    @Test
    void useStringLiteralInSet() throws IOException {
        assertThat(doExpand("[@SET newVar = #newValue#][@=newVar]"))
                .isEqualTo("newValue");
    }

    @Test
    void rejectsExcessiveMacroRecursion() {
        assertThatThrownBy(() -> doExpand("[@DEFINE recurse][@USE findme][@END][@SET findme = \"recurse\"][@recurse]"))
                .isInstanceOf(ResolverException.class)
                .hasMessageContaining("maximum macro recursion depth of "
                        + MacroTag.MAX_MACRO_RECURSION_DEPTH + " exceeded");
    }

    @Test
    void shortHandIf() throws IOException {
        assertThat(doExpand("[@IF index]Index is [@=VALUE]![@END]"))
                .isEqualTo("Index is 2!");
    }

    @Test
    void preservesTemplateNewlines() throws IOException {
        assertThat(doExpand("\n[@=Name]\r\n\n")).isEqualTo("\nHorst\r\n\n");
        assertThat(doExpand("")).isEmpty();
    }


    private String doExpand(String template) throws IOException {
        return DataTestHelper.doExpand(template, exampleData, '[', MARKER, ']');
    }
}
