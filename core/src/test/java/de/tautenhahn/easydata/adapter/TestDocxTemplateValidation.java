package de.tautenhahn.easydata.adapter;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks whether various types of XML structure violations are detected by the template validation run.
 */
class TestDocxTemplateValidation {

    public static final String WORD_DOCUMENT_XML = "word/document.xml";

    @ParameterizedTest(name = "{0}")
    @MethodSource("validTemplates")
    void positiveCase(String description, String name, String xml) {
        assertThatCode(() -> validate(name, xml)).doesNotThrowAnyException();
    }

    static Stream<Arguments> validTemplates() {
        return Stream.of(
                Arguments.of("matching nested siblings", WORD_DOCUMENT_XML, """
                        <root><p><t>(@FOR item:items)</t></p>
                        <p><t>(@IF SIZE{items}&gt;0)yes(@ELSE)no(@END)</t></p>
                        <p><t>(@DELIM),(@/FOR)</t></p></root>
                        """),
                Arguments.of("adjacent tags and arguments", WORD_DOCUMENT_XML,
                        "<root>(@IF SIZE{a} = SIZE{b})(@IF SIZE{c})(@END)(@END)</root>"),
                Arguments.of("markup across XML text events", WORD_DOCUMENT_XML,
                        "<root><p>(<![CDATA[@IF SIZE{items}]]>&gt;0)(@END)</p></root>"),
                Arguments.of("nested blocks in footer", "word/footer1.xml",
                        "<root><p>(@IF true)(@DEFINE macro)text(@END)(@END)</p></root>"));
    }

    @Test
    void closingTagInWrongXmlTag() {
        String xml = """
                <root><p>(@IF SIZE{items}&gt;0) ordinary (text)(@END)(@IF true)</p>
                    <table><p>(@END)</p></table>
                 </root>""";
        assertThatThrownBy(() -> validate(WORD_DOCUMENT_XML, xml))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Tag END at [root, table, p] is not in XML element matching opening IF at [root, p]");
    }

    @Test
    void incompleteSpecialTag() {
        String xml = "<root>(@IF SIZE{a}(@END)</root>";
        assertThatThrownBy(() -> validate(WORD_DOCUMENT_XML, xml))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsMismatchedMiddleTag() {
        String xml = "<root><p>(@FOR x:items)</p><table>(@DELIM)</table><p>(@END)</p></root>";
        assertThatThrownBy(() -> validate("word/header1.xml", xml))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("word/header1.xml")
                .hasMessageContaining("DELIM");
    }

    @Test
    void rejectsUnclosedAndCrossElementMarkup() {
        assertThatThrownBy(() -> validate(WORD_DOCUMENT_XML, "<root>(@IF true)</root>"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Missing end tag");
        assertThatThrownBy(() -> validate(WORD_DOCUMENT_XML, "<root>(@IF <b/>true)</root>"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("special markup not closed within XML element");
    }

    @Test
    void rejectsMalformedXml() {
        assertThatThrownBy(() -> validate(WORD_DOCUMENT_XML, "<root><p></root>"))
                .isInstanceOf(IOException.class).hasMessageContaining(WORD_DOCUMENT_XML);
    }

    @Test
    void distinguishesNamespacePrefixes() {
        String xml = "<root xmlns:a='urn:test' xmlns:b='urn:test2'>"
                + "<a:p>(@IF true)</a:p><b:p>(@END)</b:p></root>";
        assertThatThrownBy(() -> validate("word/footer1.xml", xml))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Tag END at [root, b:p] is not in XML element matching opening IF at [root, a:p]");
    }

    @Test
    void rejectsArchiveWithoutDocument() {
        assertThatThrownBy(() -> DocxAdapter.validateTemplate(new ByteArrayInputStream(new byte[0])))
                .isInstanceOf(IOException.class).hasMessageContaining(WORD_DOCUMENT_XML);
    }

    private void validate(String name, String xml) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            if (!WORD_DOCUMENT_XML.equals(name)) {
                zip.putNextEntry(new ZipEntry(WORD_DOCUMENT_XML));
                zip.write("<document/>".getBytes(StandardCharsets.UTF_8));
            }
            zip.putNextEntry(new ZipEntry(name));
            zip.write(xml.getBytes(StandardCharsets.UTF_8));
        }
        DocxAdapter.validateTemplate(new ByteArrayInputStream(bytes.toByteArray()));
    }
}
