package de.tautenhahn.easydata.adapter;

import java.io.FilterInputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import de.tautenhahn.easydata.DataIntoTemplate;
import de.tautenhahn.easydata.engine.AccessibleData;
import org.jspecify.annotations.NonNull;


/**
 * Can expand macros in Microsoft Word documents. Microsoft Words format DOCX is a ZIP file containing XML
 * contents. It turned out that manipulating the XML file which contains the text content goes a far way to
 * creating the wanted DOCX result. Be aware that complicated manipulations still may break the consistency of
 * the Word document. <br>
 * When creating DOCX templates with LibreOffice, load and safe the created document a second time. For some
 * reason unknown to me the data content, especially the coding of the special tags, is completely different
 * in the version saved first.
 *
 * @author TT
 */
public class DocxAdapter {

    public static final Charset ENCODING = StandardCharsets.UTF_8;
    private final byte[] buf = new byte[1024 * 4];

    private static final String SPECIAL_ENTRY_NAME = "word/document.xml";
    private static final Pattern HEADER_FOOTER_NAMES = Pattern.compile("word/(header|footer)\\d+\\.xml");

    private static final String RELATIONS_ENTRY_NAME = "word/_rels/document.xml.rels";
    private static final String CONTENT_TYPES_ENTRY_NAME = "[Content_Types].xml";

    private final DataIntoTemplate expander;

    private final MediaProvider media;

    /**
     * Creates new instance.
     *
     * @param data data to fill into the template
     */
    public DocxAdapter(AccessibleData data) {
        this(data, null);
    }

    /**
     * Creates new instance.
     *
     * @param data  data to fill into the template
     * @param media provides additional images to embed into the DOCX
     */
    public DocxAdapter(AccessibleData data, MediaProvider media) {
        this.expander = new DataIntoTemplate(new SanitizingData(data), '(', '@', ')');
        expander.getFactory().register(DocxReplaceImageTag.PATTERN, (s, r) -> new DocxReplaceImageTag(s, r, media));

        this.media = media;
    }

    /**
     * Checks whether all complex special constructs as IF, FOR, etc. have matching XML paths at their boundaries
     * in the document, headers and footers. This is necessary for the expanded document being valid DOCX.
     *
     * @param source DOCX template to check
     * @throws IOException              if the archive or XML cannot be read
     * @throws IllegalArgumentException if markup boundaries have incompatible XML paths
     */
    public static void validateTemplate(InputStream source) throws IOException {
        try (ZipInputStream ins = new ZipInputStream(source)) {
            ZipSafetyLimits counter = new ZipSafetyLimits();
            boolean documentFound = false;
            ZipEntry entry;
            while (true) {
                entry = ins.getNextEntry();
                if (entry == null) {
                    break;
                }
                counter.checkEntry(entry);
                if (!entry.isDirectory()) {
                    documentFound |= SPECIAL_ENTRY_NAME.equals(entry.getName());
                    try (InputStream safe = new SafeInputStream(ins, counter)) {
                        if (needsExpanding(entry.getName())) {
                            checkMarkupMatchesXml(safe, entry);
                        }
                        safe.transferTo(OutputStream.nullOutputStream());
                    }
                }
            }
            if (!documentFound) {
                throw new IOException("DOCX archive is missing " + SPECIAL_ENTRY_NAME);
            }
        }
    }

    private static void checkMarkupMatchesXml(InputStream safe, ZipEntry entry) throws IOException {
        try {
            new XmlMarkupValidator().validate(safe);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(entry.getName() + ": " + e.getMessage(), e);
        } catch (IOException e) {
            throw new IOException(entry.getName() + ": " + e.getMessage(), e);
        }
    }

    /**
     * Creates the document expanding any special tags in the template.
     *
     * @param source      contains the template
     * @param destination to write the result into
     * @throws IOException in case of streaming problems
     */
    public void convert(InputStream source, OutputStream destination) throws IOException {
        try (ZipInputStream ins = new ZipInputStream(source);
             ZipOutputStream out = new ZipOutputStream(destination)) {
            ZipSafetyLimits counter = new ZipSafetyLimits();
            while (true) {
                ZipEntry entry = ins.getNextEntry();
                if (entry == null) {
                    break;
                }
                counter.checkEntry(entry);
                out.putNextEntry(targetEntry(entry));
                if (!entry.isDirectory()) {
                    copyContent(ins, out, entry.getName(), counter);
                }
            }
            if (media != null) {
                media.writeContentsTo(out);
            }
        }
    }

    private ZipEntry targetEntry(ZipEntry entry) {
        String name = entry.getName();
        if (needsExpanding(name) || media != null && RELATIONS_ENTRY_NAME.equals(name)) {
            return new ZipEntry(name);
        }
        return entry;
    }

    private static boolean needsExpanding(String name) {
        return SPECIAL_ENTRY_NAME.equals(name) || HEADER_FOOTER_NAMES.matcher(name).matches();
    }

    private void copyContent(InputStream ins, OutputStream out, String name, ZipSafetyLimits counter) throws IOException {
        if (needsExpanding(name)) {
            try (InputStream safe = new SafeInputStream(ins, counter);
                 Reader reader = new InputStreamReader(safe, StandardCharsets.UTF_8);
                 OutputStream nonClosing = new NonClosingOutputStream(out);
                 Writer writer = new OutputStreamWriter(nonClosing, StandardCharsets.UTF_8)) {
                expander.fillData(reader, writer);
            }
        } else if (media != null && RELATIONS_ENTRY_NAME.equals(name)) {
            addReferences(ins, out, counter);

        } else if (media != null && CONTENT_TYPES_ENTRY_NAME.equals(name)) {
            addContentTypes(ins, out, counter);
        } else {
            copy(ins, out, counter);
        }
    }

    private void addReferences(InputStream ins, OutputStream out, ZipSafetyLimits counter) throws IOException {
        String refs = readFully(ins, counter);
        refs = insertIntoXmlTag(refs, "</Relationships>", media.getRefs());
        out.write(refs.getBytes(ENCODING));
    }

    private void addContentTypes(InputStream ins, OutputStream out, ZipSafetyLimits counter) throws IOException {
        String types = readFully(ins, counter);
        types = insertIntoXmlTag(types, "</Types>", media.getMissingContentTypes(types));
        out.write(types.getBytes(ENCODING));
    }

    private static @NonNull String readFully(InputStream ins, ZipSafetyLimits counter) throws IOException {
        try (InputStream safe = new SafeInputStream(ins, counter)) {
            return new String(safe.readAllBytes(), ENCODING);
        }
    }

    private String insertIntoXmlTag(String xml, String closingTag, String additionalContent){
     int closingTagPos = xml.indexOf(closingTag);
        if (closingTagPos < 0) {
            throw new IllegalStateException("Missing "+closingTag+" in XML content");
        }
        return xml.substring(0, closingTagPos) + additionalContent + xml.substring(closingTagPos);
    }

    private void copy(InputStream ins, OutputStream out, ZipSafetyLimits counter) throws IOException {
        try (InputStream safe = new SafeInputStream(ins, counter)) {
            while (true) {
                int read = safe.read(buf);
                if (read == -1) {
                    return;
                }
                out.write(buf, 0, read);
            }
        }
    }

    /**
     * Just to avoid closing the output ZIP before ready,
     */
    private static class NonClosingOutputStream extends FilterOutputStream {

        NonClosingOutputStream(OutputStream out) {
            super(out);
        }

        @Override
        public void close() {
            // not closing on purpose
        }
    }

    /**
     * Limits the number of entries, the size of each individual entry and the total uncompressed ZIP size.
     * Limiting the compression ratio by checking the size attributes of an entry is not done because those values can
     * be omitted or manipulated anyway.
     */
    private static final class ZipSafetyLimits {
        static final long MAX_ENTRY_SIZE = 1024L * 1024L * 1024L;
        static final long MAX_TOTAL_SIZE = 1024L * 1024L * 1024L;
        static final int MAX_ENTRIES = 10_000;

        private int numEntries;
        private long reservedSize;
        private long numRead;

        void checkEntry(ZipEntry entry) throws IOException {
            numEntries++;
            if (numEntries > MAX_ENTRIES) {
                throw new IOException("ZIP contains too many entries");
            }

            long entrySize = entry.getSize();
            if (entrySize > MAX_ENTRY_SIZE) {
                throw new IOException("ZIP entry too large");
            }

            if (entrySize > 0) {
                if (entrySize > MAX_TOTAL_SIZE - reservedSize) {
                    throw new IOException("ZIP archive too large");
                }
                reservedSize += entrySize;
            }
        }

        void countRead(long size) throws IOException {
            numRead += size;
            if (numRead > MAX_TOTAL_SIZE) {
                throw new IOException("ZIP archive too large");
            }
        }
    }

    /**
     * Limits both the size of one entry and the total uncompressed ZIP size.
     */
    private static class SafeInputStream extends FilterInputStream {

        private long numRead;

        private final ZipSafetyLimits limits;

        SafeInputStream(InputStream in, ZipSafetyLimits limits) {
            super(in);
            this.limits = limits;
        }

        @Override
        public int read() throws IOException {
            if (numRead >= ZipSafetyLimits.MAX_ENTRY_SIZE) {
                throw new IOException("ZIP bomb suspected");
            }
            int result = super.read();
            if (result >= 0) {
                numRead++;
                limits.countRead(1);
            }
            return result;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (len == 0) {
                return 0;
            }
            if (numRead >= ZipSafetyLimits.MAX_ENTRY_SIZE) {
                throw new IOException("ZIP bomb suspected");
            }
            int allowed = (int) Math.min((long) len, ZipSafetyLimits.MAX_ENTRY_SIZE - numRead);
            int result = super.read(b, off, allowed);
            if (result > 0) {
                numRead += result;
                limits.countRead(result);
            }
            return result;
        }

        @Override
        public void close() {
            // not closing on purpose
        }
    }

    /**
     * Masks a few characters to avoid destroying internal XML syntax of the DOCX.
     */
    private static class SanitizingData extends AccessibleData {

        SanitizingData(AccessibleData original) {
            super(original);
        }

        @Override
        protected String sanitize(String value) {
            return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        }
    }
}
