package nl.michaelmetternich.brxm.markdownimport.image;

import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * What an imported image may be: the CMS's own upload rules (its image validation settings), minus SVG.
 * {@code maxWidth} and {@code maxHeight} of 0 mean no limit.
 */
public record ImageRules(Set<String> extensions, long maxBytes, int maxWidth, int maxHeight) {

    /** The formats the import can read and the CMS can scale. */
    public static final Set<String> SUPPORTED = Set.of("png", "jpg", "jpeg", "gif");

    /** brXM's defaults for image uploads. */
    public static final ImageRules DEFAULT = new ImageRules(SUPPORTED, 4L * 1024 * 1024, 1920, 1280);

    public ImageRules {
        extensions = extensions.stream().map(e -> e.toLowerCase(Locale.ROOT)).filter(SUPPORTED::contains)
                .collect(Collectors.toUnmodifiableSet());
    }

    /**
     * From the CMS settings: extensions as {@code *.png}, size as {@code 4M}, {@code 500k} or bytes.
     * Missing or unreadable values fall back to the defaults.
     */
    public static ImageRules fromSettings(Iterable<String> allowedExtensions, String maxFileSize, String maxWidth,
                                          String maxHeight) {
        Set<String> extensions = allowedExtensions == null ? DEFAULT.extensions()
                : java.util.stream.StreamSupport.stream(allowedExtensions.spliterator(), false)
                        .map(e -> e.replaceFirst("^\\*?\\.", "")).collect(Collectors.toSet());
        return new ImageRules(extensions, size(maxFileSize, DEFAULT.maxBytes()),
                (int) number(maxWidth, DEFAULT.maxWidth()), (int) number(maxHeight, DEFAULT.maxHeight()));
    }

    static long size(String text, long fallback) {
        if (text == null || text.isBlank()) {
            return fallback;
        }
        String t = text.trim().toUpperCase(Locale.ROOT);
        long unit = 1;
        if (t.endsWith("K") || t.endsWith("M") || t.endsWith("G")) {
            unit = switch (t.charAt(t.length() - 1)) {
                case 'K' -> 1024L;
                case 'M' -> 1024L * 1024;
                default -> 1024L * 1024 * 1024;
            };
            t = t.substring(0, t.length() - 1).trim();
        }
        try {
            return (long) (Double.parseDouble(t) * unit);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    static long number(String text, long fallback) {
        try {
            return text == null || text.isBlank() ? fallback : Long.parseLong(text.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
