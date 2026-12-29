package de.tautenhahn.easydata.adapter;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for the {@link MediaProvider} class.
 */
class TestMediaProvider {

    @Test
    void resolvesReferenceAndReadsImageOnlyOnce() throws IOException {
        byte[] image = png(3, 5);
        AtomicInteger calls = new AtomicInteger();
        MediaProvider provider = new MediaProvider();
        String id = provider.addImage("portrait", "portrait.png", () -> {
            calls.incrementAndGet();
            return new ByteArrayInputStream(image);
        });

        MediaProvider.ImageData result = provider.getImage("portrait");
        assertThat(result.docxId()).isEqualTo(id);
        assertThat(result.width()).isEqualTo(3);
        assertThat(result.contentType()).isEqualTo("image/png");
        assertThat(provider.getImage("portrait")).isSameAs(result);
        assertThat(calls).hasValue(1);
    }

    @Test
    void rejectsUnknownDuplicateAndUnreadableImages() {
        MediaProvider provider = new MediaProvider();
        provider.addImage("broken", "image.png", () -> new ByteArrayInputStream(new byte[]{1, 2, 3}));

        assertThatThrownBy(() -> provider.getImage("missing"))
                .isInstanceOf(IOException.class).hasMessageContaining("missing");
        assertThatThrownBy(() -> provider.getImage("broken"))
                .isInstanceOf(IOException.class).hasMessageContaining("broken");
        assertThatThrownBy(() -> provider.addImage("broken", "other.png", () -> null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("broken");
        assertThatThrownBy(() -> provider.addImage("invalid", "../image.png", () -> null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static byte[] png(int width, int height) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", output);
        return output.toByteArray();
    }
}
