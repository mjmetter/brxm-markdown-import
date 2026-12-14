package nl.michaelmetternich.brxm.markdownimport;

import java.util.List;

/** The response of an import. {@code images} lists what happened to each image field (empty if none). */
public record ImportResult(String id, String path, String type, String name, String displayName,
                           boolean created, boolean published, List<String> warnings, List<ImportedImage> images) {

    /** One image field: the gallery image it now links to, and whether that image was created, replaced or reused. */
    public record ImportedImage(String field, String id, String path, String action) {
    }
}
