package nl.michaelmetternich.brxm.markdownimport;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class ImportRequestReader {

    private ImportRequestReader() {
    }

    public static ImportRequest read(Map<String, Object> frontMatter) {
        Map<String, Object> fields = new LinkedHashMap<>(frontMatter);
        String id = reserved(fields, "id");
        if (id != null) {
            try {
                id = UUID.fromString(id).toString().toLowerCase(Locale.ROOT);
            } catch (IllegalArgumentException e) {
                throw ImportException.badRequest("invalid-value", "'id' must be a UUID", "id");
            }
        }
        return new ImportRequest(id, reserved(fields, "type"), reserved(fields, "folder"),
                reserved(fields, "name"), reserved(fields, "displayName"), reserved(fields, "bodyField"),
                reserved(fields, "imageFolder"), fields);
    }

    private static String reserved(Map<String, Object> fields, String key) {
        Object value = fields.remove(key);
        if (value == null) {
            return null;
        }
        if (value instanceof String s) {
            return s.isBlank() ? null : s.trim();
        }
        if (value instanceof Number || value instanceof Boolean) {
            return value.toString();
        }
        throw ImportException.badRequest("invalid-value", "'" + key + "' must be a single value", key);
    }
}
