package de.tautenhahn.easydata;

import com.google.gson.Gson;
import de.tautenhahn.easydata.adapter.DocxAdapter;
import de.tautenhahn.easydata.adapter.LatexAdapter;
import de.tautenhahn.easydata.engine.AccessibleData;

import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintStream;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.Map;


/**
 * Command line interface for document creation.
 *
 * @author TT
 */
public final class Main {

    private static PrintStream out = System.out;

    private Main() {
        // no instances
    }

    /**
     * Command line call.
     *
     * @param args data file (JSON), template file, output file, markers (3 characters, namely opening,
     *             expression start, closing)
     * @throws IOException           in case of IO problems
     * @throws FileNotFoundException if specified file does not exist
     */
    public static void main(String... args) throws FileNotFoundException, IOException {
        if (args.length < 3) {
            out.println("""
                    Usage: Main <data> <template> <output> [markers]\s
                    where
                       data is path of a JSON file
                       template is a document template file containing special tags to be replaced
                       output is the destination file name
                       markers consists of 3 characters marking the special tags, for instance "<@>\"""");
            return;
        }
        if (args[1].equals(args[2]) || args[0].equals(args[2])) {
            throw new IllegalArgumentException("data ant template file must not be the same as output file");
        }
        AccessibleData data = getDataByJsonPath(args[0]);
        String marker = getMarker(args);
        try (InputStream src = new FileInputStream(args[1]); OutputStream destRes = new FileOutputStream(args[2])) {
            if (args[1].endsWith(".docx")) {
                if (!"(@)".equals(marker)) {
                    throw new IllegalArgumentException("for DOCX format only marker (@) is supported");
                }
                new DocxAdapter(data).convert(src, destRes);
            }
            else if (args[1].endsWith(".tex")) {
                if (!"<@>".equals(marker)) {
                    throw new IllegalArgumentException("for TeX format only marker <@> is supported");
                }
                new LatexAdapter(data).convert(src, destRes);
            } else {
                try (Reader template = new InputStreamReader(src, StandardCharsets.UTF_8);
                     Writer output = new OutputStreamWriter(destRes, StandardCharsets.UTF_8)) {
                    DataIntoTemplate expander = new DataIntoTemplate(data, marker.charAt(0), marker.charAt(1),
                            marker.charAt(2));
                    expander.fillData(template, output);
                }
            }
        }
    }

    private static String getMarker(String... args) {
        if (args.length < 4) {
            return args[1].endsWith(".docx") ? "(@)" : "<@>";
        }
        if (args[3].length() == 3) {
            return args[3];
        }
        throw new IllegalArgumentException("markers must have 3 characters: opening, marking, closing");
    }

    static void setOut(PrintStream out) {
        Main.out = out;
    }

    /**
     * Returns new instance wrapping data specified by JSON file.
     *
     * @param file path to a JSON file
     * @return new instance
     * @throws IOException in case of streaming problems
     */
    public static AccessibleData getDataByJsonPath(String file) throws IOException {
        try (InputStream json = new FileInputStream(file);
             Reader reader = new InputStreamReader(json, StandardCharsets.UTF_8)) {
            return AccessibleData.byBean(new Gson().fromJson(reader, Map.class));
        }
    }
}
