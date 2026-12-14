package nl.michaelmetternich.brxm.markdownimport;

import java.util.Optional;

import nl.michaelmetternich.brxm.markdownimport.image.GalleryImage;
import nl.michaelmetternich.brxm.markdownimport.image.ImageFile;
import nl.michaelmetternich.brxm.markdownimport.image.ImageRules;
import nl.michaelmetternich.brxm.markdownimport.mapping.MappedFields;
import nl.michaelmetternich.brxm.markdownimport.model.DocumentTypeSpec;

/**
 * What the import needs from the content repository. Implementations throw {@link ImportException}
 * (status 500, code {@code repository-error}) for repository failures.
 */
public interface DocumentStore {

    Optional<DocumentTypeSpec> documentType(String type);

    boolean folderExists(String folderPath);

    boolean exists(String folderPath, String name);

    Optional<StoredDocument> findById(String id);

    /** Whether the current user may publish documents at or below the path. */
    boolean canPublish(String path);

    StoredDocument create(String folderPath, String type, String name, String displayName,
                          MappedFields fields, boolean publish) throws DocumentInUseException;

    StoredDocument update(StoredDocument document, Optional<String> displayName,
                          MappedFields fields, boolean publish) throws DocumentInUseException;

    /** The CMS's rules for uploaded images. */
    ImageRules imageRules();

    /** Whether the path is an image gallery folder. */
    boolean galleryFolderExists(String folderPath);

    /** The image named {@code name} in the gallery folder, if there is one. */
    Optional<GalleryImage> findImage(String folderPath, String name);

    /** The id of the image the document's image field links to now (in its preview), if any. */
    Optional<String> linkedImage(StoredDocument document, String fieldPath);

    /**
     * Whether anything under /content other than the given document links to the image (a hero field or a link in
     * rich text of another document). Only what the user can read is seen.
     */
    boolean imageLinkedElsewhere(String imageId, String documentId);

    /** Adds the image to the gallery folder, with the CMS's thumbnails and variants; returns its id. */
    String createImage(String folderPath, String name, ImageFile image);

    /** Replaces the original of an existing image and regenerates its variants. */
    void replaceImage(GalleryImage existing, ImageFile image);
}
