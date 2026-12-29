package de.tautenhahn.easydata.adapter;

import org.jspecify.annotations.NonNull;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Supplier;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Holds images for inclusion in a DOCX document. Instances are not thread-safe.
 */
public class MediaProvider {
    private static final int MAX_IMAGE_BYTES = 100_000_000;
    private static final String REL = "<Relationship Id=\"{id}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"media/{fileName}\"/>";

    private int idSource = 1000;
    private final Map<String, ImageEntry> images = new LinkedHashMap<>();
    private final Map<String, ImageEntry> imagesById = new LinkedHashMap<>();
    private final Set<String> fileNames = new HashSet<>();

    /**
     * Image data and original pixel dimensions. The DOCX ID is a relationship ID.
     *
     * @param docxId      relationship ID
     * @param width       width in pixels
     * @param height      height in pixels
     * @param data        encoded image bytes
     * @param fileName    file name within word/media
     * @param contentType image MIME type
     */
    public record ImageData(String docxId, int width, int height, byte[] data, String fileName, String contentType) {
    }

    /**
     * Holds information about an image registered with a reference.
     */
    private static final class ImageEntry {
        private final String id;
        private final String name;
        private final Supplier<InputStream> supplier;
        private ImageData image;

        private ImageEntry(String id, String name, Supplier<InputStream> supplier) {
            this.id = id;
            this.name = name;
            this.supplier = supplier;
        }
    }

    /**
     * Registers an image with an EasyData reference.
     *
     * @param reference value used by the template expression
     * @param imageFile image file
     * @return the DOCX relationship ID
     */
    public String addImage(String reference, Path imageFile) {
        Objects.requireNonNull(imageFile, "imageFile");
        String name = Optional.ofNullable(imageFile.getFileName()).map(Path::toString).orElseThrow(() -> new IllegalArgumentException("imageFile name must not be null"));
        return addImage(reference, name, () -> {
            try {
                return Files.newInputStream(imageFile);
            } catch (IOException e) {
                throw new UncheckedIOException("Cannot open image " + imageFile, e);
            }
        });
    }

    /**
     * Registers an image with an EasyData reference.
     *
     * @param reference value used by the template expression
     * @param name      image file name
     * @param supplier  provides the image stream
     * @return the DOCX relationship ID
     */
    public String addImage(String reference, String name, Supplier<InputStream> supplier) {
        checkParameters(reference, name, supplier);
        String id = "rId" + ++idSource;

        String uniqueName = name;
        int suffix = 0;
        while (!fileNames.add(uniqueName)) {
            uniqueName = id + "-" + ++suffix + "-" + name;
        }
        ImageEntry entry = new ImageEntry(id, uniqueName, supplier);
        images.put(reference, entry);
        imagesById.put(id, entry);
        return id;
    }

    private void checkParameters(String reference, String name, Supplier<InputStream> supplier) {
        if (reference == null || reference.isBlank()) {
            throw new IllegalArgumentException("Image reference must not be empty");
        }
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(supplier, "supplier");
        if (!name.matches("\\w+\\.\\w+")) {
            throw new IllegalArgumentException("Invalid image file name: " + name);
        }
        if (images.containsKey(reference)) {
            throw new IllegalArgumentException("Duplicate image reference: " + reference);
        }
    }

    /**
     * Returns the image registered for the supplied EasyData reference.
     * Images are read once and reused on subsequent calls.
     *
     * @param reference EasyData reference
     * @return image bytes, relationship ID, type and dimensions
     * @throws IOException if the image is unknown, unreadable, unsupported or too large
     */
    public ImageData getImage(String reference) throws IOException {
        ImageEntry entry = images.get(reference);
        if (entry == null) {
            throw new IOException("Unknown image reference: " + reference);
        }
        if (entry.image == null) {
            entry.image = readImage(entry, reference);
        }
        return entry.image;
    }

    private static ImageData readImage(ImageEntry entry, String reference) throws IOException {
        byte[] bytes = readLimited(entry, reference);
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (input == null) {
                throw new IOException("Cannot read image for reference: " + reference);
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new IOException("Unsupported image format for reference: " + reference);
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width <= 0 || height <= 0) {
                    throw new IOException("Invalid image dimensions for reference: " + reference);
                }
                String type = getContentType(reference, reader);
                return new ImageData(entry.id, width, height, bytes, entry.name, type);
            } finally {
                reader.dispose();
            }
        }
    }

    private static @NonNull String getContentType(String reference, ImageReader reader) throws IOException {
        String format = reader.getFormatName().toLowerCase(Locale.ROOT);
        return switch (format) {
            case "jpg", "jpeg" -> "image/jpeg";
            case "png" -> "image/png";
            case "gif" -> "image/gif";
            case "bmp" -> "image/bmp";
            case "tif", "tiff" -> "image/tiff";
            default -> contentType(reader, format, reference);
        };
    }

    private static byte @NonNull [] readLimited(ImageEntry entry, String reference) throws IOException {
        byte[] bytes;
        try (InputStream input = entry.supplier.get()) {
            if (input == null) {
                throw new IOException("Image stream is null for reference: " + reference);
            }
            bytes = input.readNBytes(MAX_IMAGE_BYTES + 1);
        } catch (UncheckedIOException e) {
            throw new IOException("Cannot read image for reference: " + reference, e);
        }
        if (bytes.length > MAX_IMAGE_BYTES) {
            throw new IOException("Image exceeds size limit for reference: " + reference);
        }
        return bytes;
    }

    private static String contentType(ImageReader reader, String format, String reference) throws IOException {
        if (reader.getOriginatingProvider() != null) {
            for (String type : reader.getOriginatingProvider().getMIMETypes()) {
                if (type != null && type.matches("image/[A-Za-z0-9!#$&^_.+-]+")) {
                    return type;
                }
            }
        }
        throw new IOException("No image content type for format " + format + " and reference: " + reference);
    }

    String getRefs() {
        StringBuilder result = new StringBuilder();
        for (ImageEntry image : imagesById.values()) {
            result.append(REL.replace("{id}", image.id).replace("{fileName}", escapeXml(image.name)));
        }
        return result.toString();
    }

    String getMissingContentTypes(String original) throws IOException {
        Map<String, String> existingTypes = new LinkedHashMap<>();
        for (Map.Entry<String, ImageEntry> image : images.entrySet()) {
            if (image.getValue().image == null) {
                image.getValue().image = readImage(image.getValue(), image.getKey());
            }
            String type = image.getValue().image.contentType();
            String ext = image.getValue().name.substring(image.getValue().name.lastIndexOf('.') + 1);
            existingTypes.put(type, escapeXml(ext.toLowerCase(Locale.ROOT)));
        }
        StringBuilder result = new StringBuilder(26);
        for (Map.Entry<String, String> entry : existingTypes.entrySet()) {
            String type = entry.getKey();
            String ext = "Extension=\"" + entry.getValue() + "\"";
            if (!original.contains(ext)) {
                result.append("<Default ").append(ext).append(" ContentType=\"").append(type).append("\"/>");
            }
        }
        return result.toString();
    }

    void writeContentsTo(ZipOutputStream out) throws IOException {
        for (ImageEntry image : imagesById.values()) {
            out.putNextEntry(new ZipEntry("word/media/" + image.name));
            if (image.image != null) {
                out.write(image.image.data());
            } else {
                try (InputStream input = image.supplier.get()) {
                    if (input == null) {
                        throw new IOException("Image stream is null for " + image.name);
                    }
                    input.transferTo(out);
                } catch (UncheckedIOException e) {
                    throw new IOException("Cannot read image " + image.name, e);
                }
            }
        }
    }

    private static String escapeXml(String value) {
        return value.replace("&", "&amp;").replace("\"", "&quot;")
                .replace("<", "&lt;").replace(">", "&gt;");
    }
}
