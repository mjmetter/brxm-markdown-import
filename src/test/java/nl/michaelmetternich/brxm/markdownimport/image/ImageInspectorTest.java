package nl.michaelmetternich.brxm.markdownimport.image;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.awt.Color;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import nl.michaelmetternich.brxm.markdownimport.ImportException;

class ImageInspectorTest {

    private static String code(String fileName, byte[] content, ImageRules rules) {
        return assertThrows(ImportException.class,
                () -> ImageInspector.inspect("website:image", fileName, content, rules)).code();
    }

    @Test
    void acceptsAPngAndReadsItsSizeTypeAndHash() {
        byte[] png = TestImages.png(Color.ORANGE);
        ImageFile file = ImageInspector.inspect("website:image", "images/hero.png", png, ImageRules.DEFAULT);
        assertEquals("hero.png", file.fileName());
        assertEquals("image/png", file.mimeType());
        assertEquals(120, file.width());
        assertEquals(63, file.height());
        assertEquals(ImageInspector.sha256(png), file.sha256());
    }

    @Test
    void acceptsJpegUnderBothExtensionsAndGif() {
        byte[] jpeg = TestImages.image("jpeg", 20, 10, Color.BLUE);
        assertEquals("image/jpeg", ImageInspector.inspect("f", "a.jpg", jpeg, ImageRules.DEFAULT).mimeType());
        assertEquals("image/jpeg", ImageInspector.inspect("f", "a.JPEG", jpeg, ImageRules.DEFAULT).mimeType());
        byte[] gif = TestImages.image("gif", 20, 10, Color.RED);
        assertEquals("image/gif", ImageInspector.inspect("f", "a.gif", gif, ImageRules.DEFAULT).mimeType());
    }

    @Test
    void rejectsTypesTheRulesDontAllow() {
        assertEquals("image-type-not-allowed", code("logo.svg", "<svg/>".getBytes(StandardCharsets.UTF_8),
                ImageRules.DEFAULT));
        assertEquals("image-type-not-allowed", code("noextension", TestImages.png(Color.RED), ImageRules.DEFAULT));
        ImageRules pngOnly = new ImageRules(Set.of("png"), 1_000_000, 0, 0);
        assertEquals("image-type-not-allowed", code("a.gif", TestImages.image("gif", 5, 5, Color.RED), pngOnly));
    }

    @Test
    void rejectsContentThatDoesNotMatchTheExtension() {
        assertEquals("invalid-image", code("a.jpg", TestImages.png(Color.RED), ImageRules.DEFAULT));
        assertEquals("invalid-image", code("a.png", "not an image".getBytes(StandardCharsets.UTF_8),
                ImageRules.DEFAULT));
        assertEquals("invalid-image", code("a.png", new byte[0], ImageRules.DEFAULT));
    }

    @Test
    void rejectsTooManyBytesOrPixels() {
        byte[] png = TestImages.png(Color.RED);
        assertEquals("image-too-large", code("a.png", png, new ImageRules(Set.of("png"), png.length - 1, 0, 0)));
        assertEquals("image-too-large", code("a.png", png, new ImageRules(Set.of("png"), 1_000_000, 100, 0)));
        assertEquals("image-too-large", code("a.png", png, new ImageRules(Set.of("png"), 1_000_000, 0, 50)));
    }

    @Test
    void readsTheCmsUploadSettingsAndLeavesOutSvg() {
        ImageRules rules = ImageRules.fromSettings(List.of("*.jpg", "*.PNG", "*.svg"), "4M", "1920", "1280");
        assertEquals(Set.of("jpg", "png"), rules.extensions());
        assertEquals(4L * 1024 * 1024, rules.maxBytes());
        assertEquals(1920, rules.maxWidth());
        assertEquals(1280, rules.maxHeight());
        assertEquals(500L * 1024, ImageRules.fromSettings(null, "500k", null, null).maxBytes());
        assertEquals(ImageRules.DEFAULT, ImageRules.fromSettings(null, "lots", "wide", null));
    }
}
