package nl.michaelmetternich.brxm.markdownimport.image;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.Locale;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

import nl.michaelmetternich.brxm.markdownimport.ImportException;

/**
 * Checks an uploaded image against the {@link ImageRules} before anything is written: the extension, the
 * size, that the content really is an image of that format (read from the content, not the name), and
 * its dimensions. Only the header is read for the dimensions; the CMS decodes the image when it stores it.
 */
public final class ImageInspector {

    private ImageInspector() {
    }

    public static ImageFile inspect(String field, String fileName, byte[] content, ImageRules rules) {
        String extension = extension(fileName);
        if (!rules.extensions().contains(extension)) {
            throw ImportException.badRequest("image-type-not-allowed", "'" + fileName
                    + "' is not an allowed image type; allowed: " + String.join(", ", rules.extensions().stream()
                            .sorted().toList()), field);
        }
        if (content.length == 0) {
            throw ImportException.badRequest("invalid-image", "'" + fileName + "' is empty", field);
        }
        if (content.length > rules.maxBytes()) {
            throw ImportException.badRequest("image-too-large", "'" + fileName + "' is " + content.length
                    + " bytes; the maximum is " + rules.maxBytes(), field);
        }
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(content))) {
            Iterator<ImageReader> readers = in == null ? null : ImageIO.getImageReaders(in);
            if (readers == null || !readers.hasNext()) {
                throw notAnImage(field, fileName);
            }
            ImageReader reader = readers.next();
            try {
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                String expected = extension.equals("jpg") ? "jpeg" : extension;
                if (!format.equals(expected)) {
                    throw ImportException.badRequest("invalid-image", "'" + fileName + "' is not a " + extension
                            + " image (its content is " + format + ")", field);
                }
                reader.setInput(in, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if ((rules.maxWidth() > 0 && width > rules.maxWidth())
                        || (rules.maxHeight() > 0 && height > rules.maxHeight())) {
                    throw ImportException.badRequest("image-too-large", "'" + fileName + "' is " + width + "x"
                            + height + " pixels; the maximum is " + rules.maxWidth() + "x" + rules.maxHeight(),
                            field);
                }
                return new ImageFile(fileName(fileName), content, "image/" + format, width, height,
                        sha256(content));
            } finally {
                reader.dispose();
            }
        } catch (IOException e) {
            throw notAnImage(field, fileName);
        }
    }

    /** The last segment of the reference: {@code images/hero.png} becomes {@code hero.png}. */
    public static String fileName(String reference) {
        return reference.substring(reference.lastIndexOf('/') + 1);
    }

    public static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String extension(String fileName) {
        String name = fileName(fileName);
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static ImportException notAnImage(String field, String fileName) {
        return ImportException.badRequest("invalid-image", "'" + fileName + "' is not a readable image", field);
    }
}
