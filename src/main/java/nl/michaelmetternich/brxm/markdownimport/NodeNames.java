package nl.michaelmetternich.brxm.markdownimport;

import java.text.Normalizer;
import java.util.Locale;

public final class NodeNames {

    private static final String ILLEGAL = "/:[]*|";

    private NodeNames() {
    }

    /** Lower-case ASCII slug: diacritics stripped, other runs of characters become a single dash. */
    public static String slugify(String text) {
        String decomposed = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        String slug = decomposed.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-");
        return slug.replaceAll("^-+|-+$", "");
    }

    /** Returns the name if it is usable as a JCR node name, else throws 400 {@code invalid-name}. */
    public static String validate(String name) {
        if (name == null || name.isBlank()) {
            throw ImportException.badRequest("invalid-name", "The document name is empty", "name");
        }
        if (!name.equals(name.trim()) || name.equals(".") || name.equals("..")) {
            throw ImportException.badRequest("invalid-name", "Invalid document name '" + name + "'", "name");
        }
        for (char c : name.toCharArray()) {
            if (ILLEGAL.indexOf(c) >= 0 || Character.isISOControl(c)) {
                throw ImportException.badRequest("invalid-name",
                        "The document name contains a character that is not allowed: " + name, "name");
            }
        }
        return name;
    }
}
