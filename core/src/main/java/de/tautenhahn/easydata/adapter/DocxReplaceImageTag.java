package de.tautenhahn.easydata.adapter;

import de.tautenhahn.easydata.engine.AccessibleData;
import de.tautenhahn.easydata.resolvers.Resolver;
import de.tautenhahn.easydata.tokenizer.Token;
import org.jspecify.annotations.NonNull;

import java.io.IOException;
import java.io.Writer;
import java.util.Iterator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


/**
 * Executes replacing the reference of the first DOCX image inside the (@REPLACE_IMAGE) complex tag. This tag can only
 * be used in DOCX templates in connection with the {@link de.tautenhahn.easydata.adapter.DocxAdapter}
 * which must provide the actual images and register them in the reference part of the DOCX.
 * Beside changing the image, it will cause any other EasyData tags before the end of the image to be ignored.
 * Therefre, it is recommended (while not required) to use this tag only in the alternative text of an image.
 *
 * @author TT
 */
public class DocxReplaceImageTag implements Resolver {

    /**
     * Value expression. The regex matches invalid expressions too but is needed here only to recognize the tag
     * type.
     */
    public static final String REGEX_SIMPLE_EXPRESSION = "\\w[\\w\\${}\\.\\)\\(\\[\\]]*[\\w})]+";

    /**
     * Pattern to define this tag type, matches complete content.
     */
    public static final Pattern PATTERN = Pattern.compile("REPLACE_IMAGE *(" + REGEX_SIMPLE_EXPRESSION + ") *(ADJUST_HEIGHT|ADJUST_WIDTH)? *");

    private static final Pattern SIZE_PATTERN = Pattern.compile("(<wp:extent cx=\")(\\d+)(\" cy=\")(\\d+)(\"/>)");
    private static final Pattern IMAGE_SIZE_PATTERN = Pattern.compile("(<a:ext cx=\")(\\d+)(\" cy=\")(\\d+)(\"/>)");
    private static final Pattern REFERENCE_PATTERN = Pattern.compile("(<\\w+:blip \\w+:embed=\")(rId\\d+)(\"/?>)");
    private static final int MAX_LENGTH = 10_000;

    private final String nameExpression;

    /**
     * How to handle image and viewport size.
     */
    private enum Mode {
        /**
         * change height to keep aspect ratio.
         */
        ADJUST_HEIGHT,
        /**
         * change width to keep aspect ratio.
         */
        ADJUST_WIDTH,
        /**
         * do not adjust size.
         */
        NONE
    }

    private final Mode mode;
    private final MediaProvider media;
    private final String content;

    DocxReplaceImageTag(Matcher start, Iterator<Token> remaining, MediaProvider media) {
        nameExpression = start.group(1);
        mode = toMode(start.group(2));
        content = readUntilImageClosed(remaining);

        this.media = media;
    }

    private @NonNull Mode toMode(String modeString) {
        return switch (modeString) {
            case "ADJUST_HEIGHT" -> Mode.ADJUST_HEIGHT;
            case "ADJUST_WIDTH" -> Mode.ADJUST_WIDTH;
            default -> Mode.NONE;
        };
    }

    private @NonNull String readUntilImageClosed(Iterator<Token> remaining) {
        StringBuilder imageContent = new StringBuilder(100);
        while (remaining.hasNext() && imageContent.length() < MAX_LENGTH && !imageContent.toString().contains("</pic:pic>")) {
            imageContent.append(remaining.next().content());
        }
        String result = imageContent.toString();
        if (!result.contains("</pic:pic>")) {
            throw new IllegalArgumentException("No closing </pic:pic> found for image tag");
        }
        return result;
    }

    @Override
    public void resolve(Token start, AccessibleData data, Writer output) throws IOException {

        String name = data.getString(nameExpression);
        MediaProvider.ImageData image = media.getImage(name);
        Matcher refMatcher = REFERENCE_PATTERN.matcher(content);
        String result = refMatcher.replaceFirst(m -> m.group(1) + image.docxId() + m.group(3));
        for (Pattern pattern : new Pattern[]{SIZE_PATTERN, IMAGE_SIZE_PATTERN}) {
            Matcher sizeMatcher = pattern.matcher(result);
            result = sizeMatcher.replaceFirst(m -> {
                int width = Integer.parseInt(m.group(2));
                int height = Integer.parseInt(m.group(4));
                switch (mode) {
                    case ADJUST_HEIGHT -> height = image.height() * width / image.width();
                    case ADJUST_WIDTH -> width = image.width() * height / image.height();
                    default -> { // do nothing
                    }
                }
                return m.group(1) + width + m.group(3) + height + m.group(5);
            });
        }
        output.write(result);
    }
}
