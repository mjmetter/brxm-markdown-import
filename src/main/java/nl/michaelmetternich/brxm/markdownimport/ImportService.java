package nl.michaelmetternich.brxm.markdownimport;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import nl.michaelmetternich.brxm.markdownimport.mapping.FieldMapper;
import nl.michaelmetternich.brxm.markdownimport.mapping.MappedFields;
import nl.michaelmetternich.brxm.markdownimport.markdown.FrontMatterParser;
import nl.michaelmetternich.brxm.markdownimport.markdown.MarkdownRenderer;
import nl.michaelmetternich.brxm.markdownimport.markdown.ParsedMarkdown;
import nl.michaelmetternich.brxm.markdownimport.model.DocumentTypeSpec;

/**
 * Creates a document (no {@code id} in the front matter) or updates the one with that id. Everything is
 * validated before the first write.
 */
public final class ImportService {

    private final DocumentStore store;
    private final String contentRoot;
    private final FieldMapper mapper;

    public ImportService(DocumentStore store, String contentRoot, FieldMapper mapper) {
        this.store = store;
        this.contentRoot = contentRoot.endsWith("/") ? contentRoot.substring(0, contentRoot.length() - 1) : contentRoot;
        this.mapper = mapper;
    }

    public ImportResult importMarkdown(String markdown, boolean publish) {
        ParsedMarkdown parsed = FrontMatterParser.parse(markdown);
        ImportRequest request = ImportRequestReader.read(parsed.frontMatter());
        String html = MarkdownRenderer.toHtml(parsed.body());
        try {
            return request.id() == null ? create(request, html, publish) : update(request, html, publish);
        } catch (DocumentInUseException e) {
            throw new ImportException(409, "document-in-use", e.getMessage());
        }
    }

    private ImportResult create(ImportRequest request, String html, boolean publish) throws DocumentInUseException {
        if (request.type() == null) {
            throw ImportException.badRequest("missing-type", "Set 'type' in the front matter", "type");
        }
        DocumentTypeSpec type = store.documentType(request.type()).orElseThrow(() ->
                ImportException.badRequest("unknown-type", "Unknown document type " + request.type(), "type"));
        if (request.folder() == null) {
            throw ImportException.badRequest("missing-folder", "Set 'folder' in the front matter", "folder");
        }
        String folder = resolveFolder(request.folder());
        if (!store.folderExists(folder)) {
            throw ImportException.badRequest("folder-not-found", "Folder not found: " + folder, "folder");
        }
        MappedFields fields = mapper.map(type, request.fieldValues(), html, Optional.ofNullable(request.bodyField()));
        String displayName = request.displayName() != null ? request.displayName()
                : fields.string(type.prefix() + ":title").filter(s -> !s.isBlank()).orElseThrow(() ->
                        ImportException.badRequest("missing-display-name",
                                "Set 'displayName' or '" + type.prefix() + ":title' in the front matter",
                                "displayName"));
        String name = NodeNames.validate(request.name() != null ? request.name() : NodeNames.slugify(displayName));
        if (store.exists(folder, name)) {
            throw new ImportException(409, "name-exists",
                    "A document named '" + name + "' already exists in " + folder
                            + "; add its id to the front matter to update it", "name");
        }
        checkPublish(folder, publish);
        StoredDocument doc = store.create(folder, type.name(), name, displayName, fields, publish);
        return result(doc, true, publish, List.of());
    }

    private ImportResult update(ImportRequest request, String html, boolean publish) throws DocumentInUseException {
        // Only documents below the content root can be updated, same as for create.
        StoredDocument existing = store.findById(request.id())
                .filter(doc -> doc.path().startsWith(contentRoot + "/"))
                .orElseThrow(() ->
                        new ImportException(404, "document-not-found", "No document with id " + request.id(), "id"));
        if (request.type() != null && !request.type().equals(existing.type())) {
            throw ImportException.badRequest("type-mismatch", "The document is a " + existing.type()
                    + ", the front matter says " + request.type(), "type");
        }
        DocumentTypeSpec type = store.documentType(existing.type()).orElseThrow(() ->
                ImportException.badRequest("unknown-type", "Unknown document type " + existing.type(), "type"));
        List<String> warnings = new ArrayList<>();
        String currentFolder = existing.path().substring(0, existing.path().lastIndexOf('/'));
        if (request.folder() != null && !resolveFolder(request.folder()).equals(currentFolder)) {
            warnings.add("'folder' is ignored when updating: documents are not moved");
        }
        if (request.name() != null && !request.name().equals(existing.name())) {
            warnings.add("'name' is ignored when updating: documents are not renamed");
        }
        MappedFields fields = mapper.map(type, request.fieldValues(), html, Optional.ofNullable(request.bodyField()));
        checkPublish(existing.path(), publish);
        StoredDocument doc = store.update(existing, Optional.ofNullable(request.displayName()), fields, publish);
        return result(doc, false, publish, warnings);
    }

    private void checkPublish(String path, boolean publish) {
        if (publish && !store.canPublish(path)) {
            throw new ImportException(403, "publish-not-allowed", "You are not allowed to publish in " + path);
        }
    }

    /** Relative folders are resolved against the content root; absolute ones must be inside it. */
    private String resolveFolder(String folder) {
        for (String segment : folder.split("/")) {
            if (segment.equals("..") || segment.equals(".")) {
                throw ImportException.badRequest("invalid-folder", "Invalid folder: " + folder, "folder");
            }
        }
        String path = folder.startsWith("/") ? folder : contentRoot + "/" + folder;
        path = path.replaceAll("/+", "/");
        if (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        if (!path.equals(contentRoot) && !path.startsWith(contentRoot + "/")) {
            throw ImportException.badRequest("invalid-folder",
                    "The folder must be inside " + contentRoot + ": " + folder, "folder");
        }
        return path;
    }

    private static ImportResult result(StoredDocument doc, boolean created, boolean published, List<String> warnings) {
        return new ImportResult(doc.id(), doc.path(), doc.type(), doc.name(), doc.displayName(),
                created, published, warnings);
    }
}
