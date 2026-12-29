package de.tautenhahn.easydata.adapter;

import de.tautenhahn.easydata.DataIntoTemplate;
import de.tautenhahn.easydata.DataTestHelper;
import de.tautenhahn.easydata.engine.AccessibleData;
import org.apache.poi.openxml4j.exceptions.InvalidFormatException;
import org.junit.jupiter.api.Test;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for embedding images into DOCX files.
 */
class TestDocxImageIntegration {
    private static final String DOCUMENT_XML = """
            <x:y>
               <pic:pic xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">
                   <pic:nvPicPr>
                       <pic:cNvPr id="1" name="Image1" descr="(@REPLACE_IMAGE img.name ADJUST_HEIGHT)">
                           <a:extLst>
                               <a:ext uri="{C183D7F6-B498-43B3-948B-1728B52AA6E4}">
                                   <adec:decorative xmlns:adec="http://schemas.microsoft.com/office/drawing/2017/decorative" val="0"/>
                               </a:ext>
                           </a:extLst>
                       </pic:cNvPr>
                       <pic:cNvPicPr>
                           <a:picLocks noChangeAspect="1" noChangeArrowheads="1"/>
                       </pic:cNvPicPr>
                   </pic:nvPicPr>
                   <pic:blipFill>
                       <a:blip r:embed="rId4"/>
                       <a:stretch>
                           <a:fillRect/>
                       </a:stretch>
                   </pic:blipFill>
                   <pic:spPr bwMode="auto">
                       <a:xfrm>
                           <a:off x="0" y="0"/>
                           <a:ext cx="807331" cy="949960"/>
                       </a:xfrm>
                       <a:prstGeom prst="rect">
                           <a:avLst/>
                       </a:prstGeom>
                   </pic:spPr>
               </pic:pic>
             </x:y>
            """;

    @Test
    void replacesImageInDocumentXml() throws Exception {
        AccessibleData data = AccessibleData.byBean(Map.of("img", Map.of("name", "test")));
        DataIntoTemplate macroExpander = new DataIntoTemplate(data, '(', '@', ')');

        MediaProvider provider = new MediaProvider();
        provider.addImage("test", Path.of("src", "test", "resources", "hamster.jpg"));
        macroExpander.getFactory().register(DocxReplaceImageTag.PATTERN, (s, r) -> new DocxReplaceImageTag(s, r, provider));

        try (Reader reader = new StringReader(DOCUMENT_XML); Writer writer = new StringWriter()) {
            macroExpander.fillData(reader, writer);
            String result = writer.toString();
            assertThat(result).doesNotContain("(@REPLACE_IMAGE test ADJUST_HEIGHT)")
                    .contains("r:embed=\"rId1001\"")
                    .contains("<a:ext cx=\"807331\" cy=\"603883\"/>");
        }
    }

    @Test
    void rejectsUnknownReferenceAndUnreadableImageDuringConversion() {

        MediaProvider media = new MediaProvider();
        assertThatThrownBy(() -> convert(media, "{images:[{name:'missing'}]}"))
                .isInstanceOf(IOException.class).hasStackTraceContaining("missing");
        media.addImage("bad", "bad.png", () -> new ByteArrayInputStream(new byte[]{1, 2, 3}));
        assertThatThrownBy(() -> convert(media, "{images:[{name:'bad'}]}"))
                .isInstanceOf(IOException.class).hasStackTraceContaining("bad");
    }

    @Test
    void addsContentTypeForReplacementImage() throws IOException, InvalidFormatException {
        MediaProvider media = new MediaProvider();
        media.addImage("Erwin", Path.of("src", "test", "resources", "Mustermann.png"));

        byte[] converted = convert(media, "{images:[{name:'Erwin'}]}");
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(converted))) {
            ZipEntry entry;
            boolean contentTypeFound = false;
            while ((entry = zip.getNextEntry()) != null) {
                if ("[Content_Types].xml".equals(entry.getName())) { // NOPMD
                    String contentTypes = new String(zip.readAllBytes(), StandardCharsets.UTF_8);
                    assertThat(contentTypes).contains("Extension=\"png\"", "ContentType=\"image/png\"");
                    contentTypeFound = true;
                    break;
                }
            }
            assertThat(contentTypeFound).isTrue();
        }
    }

    private static byte[] convert(MediaProvider media, String json) throws IOException, InvalidFormatException {
        Path tempFile = Files.createTempFile("test", ".docx");
        try (InputStream src = TestDocxImageIntegration.class.getResourceAsStream("/images.docx");
             OutputStream dest = Files.newOutputStream(tempFile)) {
            new DocxDefragmenter().reorganize(src, dest);
        }
        byte[] converted;
        try (ByteArrayOutputStream output = new ByteArrayOutputStream();
             InputStream input = Files.newInputStream(tempFile)) {
            new DocxAdapter(DataTestHelper.getDataFromJsonContent(json), media)
                    .convert(input, output);
            converted = output.toByteArray();
        } finally {
            Files.delete(tempFile);
        }
        return converted;
    }
}
