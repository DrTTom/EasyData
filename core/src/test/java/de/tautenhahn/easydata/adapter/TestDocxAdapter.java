package de.tautenhahn.easydata.adapter;

import de.tautenhahn.easydata.DataTestHelper;
import de.tautenhahn.easydata.engine.AccessibleData;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.assertj.core.api.Assertions.assertThat;


/**
 * Unit tests for handling DOCX files. Note that if the template is created with LibreOffice, it has to be
 * re-opened and saved again for correct format!
 *
 * @author TT
 */
class TestDocxAdapter {

    /**
     * Make sure that converting runs without error. Look into the created DOCX file to assert that it has
     * correct content.
     *
     * @throws IOException to appear in test protocol
     */
    @Test
    void createDocument() throws IOException {
        Path outputPath = Paths.get("build", "example.docx");
        try (InputStream source = TestDocxAdapter.class.getResourceAsStream("/example.docx");
             OutputStream destination = Files.newOutputStream(outputPath)) {
            DocxAdapter systemUnderTest = new DocxAdapter(DataTestHelper.getData("/data.json"));
            systemUnderTest.convert(source, destination);
        }
        assertThat(Files.exists(outputPath)).isTrue();
    }

    /**
     * Now try embedding images into the DOCX. The template document contains a placeholder image with a REPLACE_IMAGE
     * tag in its alternative text.
     *
     * @throws Exception to appear in the test protocol
     */
    @Test
    void embedImages() throws Exception {
        MediaProvider media = new MediaProvider();
        media.addImage("Erwin", Path.of("src", "test", "resources", "Mustermann.png"));
        media.addImage("Knusperinchen", Path.of("src", "test", "resources", "hamster.jpg"));

        String data = "{images: [{name:\"Erwin\"}, {name:\"Knusperinchen\"}]}";
        AccessibleData ad = DataTestHelper.getDataFromJsonContent(data);
        Path tempFile = Files.createTempFile("test", ".docx");
        try (InputStream src = TestDocxImageIntegration.class.getResourceAsStream("/images.docx");
             OutputStream dest = Files.newOutputStream(tempFile)) {
            new DocxDefragmenter().reorganize(src, dest);
        }

        Path outputPath = Paths.get("build", "images.docx");
        try (InputStream src = Files.newInputStream(tempFile); OutputStream dest = Files.newOutputStream(outputPath)) {
            DocxAdapter systemUnderTest = new DocxAdapter(ad, media);
            systemUnderTest.convert(src, dest);
        } finally {
            Files.delete(tempFile);
        }
        assertThat(Files.exists(outputPath)).isTrue();
    }
}
