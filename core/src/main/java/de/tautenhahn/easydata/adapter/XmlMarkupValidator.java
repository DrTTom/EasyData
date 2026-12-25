package de.tautenhahn.easydata.adapter;

import org.jspecify.annotations.NonNull;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/**
 * Checks whether the special content matches with XML structure: omitted or repeated text parts must begin and end
 * within matching XML tags. That ensures that the expanding result will still be well-formed XML. However, this test
 * cannot enforce that the resulting XML will comply to some specific Schema.
 */
final class XmlMarkupValidator {

    private static final Map<String, String> COMPLEX_TAG_NAMES = Map.of("FOR", "DELIM",
            "IF", "ELSE",
            "INDENT", "VALUE",
            "DEFINE", "COMMENT", "MARKUP_ONLY", "COMMENT", "REPLACEMENT", "COMMENT");
    private static final Set<String> MIDDLE_TAGS = new HashSet<>(COMPLEX_TAG_NAMES.values());

    private final Deque<Section> stack = new ArrayDeque<>();
    private final List<XmlName> path = new ArrayList<>();

    void validate(InputStream input) throws IOException {
        XMLInputFactory factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        StringBuilder textContent = new StringBuilder();
        XMLStreamReader reader;
        try {
            reader = factory.createXMLStreamReader(input);
            try {
                while (reader.hasNext()) {
                    switch (reader.next()) {
                        case XMLStreamConstants.START_ELEMENT -> {
                            textContent = checkTextContent(textContent);
                            path.add(new XmlName(reader.getPrefix(), reader.getLocalName(), reader.getNamespaceURI()));
                        }
                        case XMLStreamConstants.END_ELEMENT -> {
                            textContent = checkTextContent(textContent);
                            path.removeLast();
                        }
                        case XMLStreamConstants.CHARACTERS, XMLStreamConstants.CDATA, XMLStreamConstants.SPACE ->
                                textContent.append(reader.getText());
                        default -> {
                        }
                    }
                }
                if (!stack.isEmpty()) {
                    throw new IllegalArgumentException("Missing end tag for " + stack.peek().type());
                }
            } finally {
                reader.close();
            }
        } catch (XMLStreamException e) {
            throw new IOException("Cannot read XML template", e);
        }
    }

    private @NonNull StringBuilder checkTextContent(StringBuilder textContent) {
        if (textContent.isEmpty()) {
            return textContent;
        }
        checkText(textContent.toString(), path);
        return new StringBuilder();
    }

    private void checkText(String text, List<XmlName> xmlPath) {
        Pattern specialTag = Pattern.compile("\\(@(/?\\w+)( [^@]*)?\\)");
        Matcher matcher = specialTag.matcher(text);
        int pos = 0;
        while (matcher.find(pos)) {
            checkMarkup(matcher.group(1), xmlPath);
            pos = matcher.end(1);
        }
        Matcher incomplete = Pattern.compile("\\(@").matcher(text);
        if (incomplete.find(pos)) {
            throw new IllegalArgumentException("special markup not closed within XML element " + text);
        }
    }

    private void checkMarkup(String tagName, List<XmlName> xmlPath) {
        if (isOpening(tagName)) {
            stack.push(new Section(tagName, List.copyOf(xmlPath)));
        } else if (isMiddle(tagName)) {
            checkMatchesOpening(tagName, t -> tagName.equals(COMPLEX_TAG_NAMES.get(t)), xmlPath);
        } else if (isClosing(tagName)) {
            checkMatchesOpening(tagName, t -> "END".equals(tagName) || tagName.equals('/' + t), xmlPath);
            stack.pop();
        }
    }

    private boolean isOpening(String tagName) {
        return COMPLEX_TAG_NAMES.containsKey(tagName);
    }

    private boolean isMiddle(String tagName) {
        return MIDDLE_TAGS.contains(tagName);
    }

    private boolean isClosing(String tagName) {
        return "END".equals(tagName) || tagName.startsWith("/");
    }

    private void checkMatchesOpening(String tagName, Predicate<String> acceptOpenTag, List<XmlName> xmlPath) {
        if (stack.isEmpty()) {
            throw new IllegalArgumentException("No markup tag open when reading " + tagName + " at " + xmlPath);
        }
        Section open = stack.peek();
        if (!acceptOpenTag.test(open.type())) {
            throw new IllegalArgumentException("Cannot have tag " + tagName + " at " + xmlPath + " without open " + open.type());
        }
        if (!open.path().equals(xmlPath)) {
            throw new IllegalArgumentException("Tag " + tagName + " at " + xmlPath + " is not in XML element matching opening " + open.type() + " at " + open.path());
        }
    }

    private record XmlName(String prefix, String localName, String namespace) {
        @Override
        public String toString() {
            return prefix == null || prefix.isEmpty() ? localName : prefix + ":" + localName;
        }
    }

    private record Section(String type, List<XmlName> path) {
    }
}
