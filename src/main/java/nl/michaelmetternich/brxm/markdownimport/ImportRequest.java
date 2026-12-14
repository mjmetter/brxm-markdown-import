package nl.michaelmetternich.brxm.markdownimport;

import java.util.Map;

/** The reserved front matter keys, plus everything else as field values. Reserved keys may be null. */
public record ImportRequest(String id, String type, String folder, String name, String displayName,
                            String bodyField, String imageFolder, Map<String, Object> fieldValues) {
}
