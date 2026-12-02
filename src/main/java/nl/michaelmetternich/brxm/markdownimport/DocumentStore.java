package nl.michaelmetternich.brxm.markdownimport;

import java.util.Optional;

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
}
