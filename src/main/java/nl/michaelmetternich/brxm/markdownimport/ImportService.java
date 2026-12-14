package nl.michaelmetternich.brxm.markdownimport;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import nl.michaelmetternich.brxm.markdownimport.ImportResult.ImportedImage;
import nl.michaelmetternich.brxm.markdownimport.image.GalleryImage;
import nl.michaelmetternich.brxm.markdownimport.image.ImageFile;
import nl.michaelmetternich.brxm.markdownimport.image.ImageInspector;
import nl.michaelmetternich.brxm.markdownimport.image.ImageRules;
import nl.michaelmetternich.brxm.markdownimport.image.UploadedFile;
import nl.michaelmetternich.brxm.markdownimport.mapping.FieldMapper;
import nl.michaelmetternich.brxm.markdownimport.mapping.FieldValue;
import nl.michaelmetternich.brxm.markdownimport.mapping.FieldValue.ImageFileValue;
import nl.michaelmetternich.brxm.markdownimport.mapping.FieldValue.ImageLinkValue;
import nl.michaelmetternich.brxm.markdownimport.mapping.MappedFields;
import nl.michaelmetternich.brxm.markdownimport.markdown.FrontMatterParser;
import nl.michaelmetternich.brxm.markdownimport.markdown.MarkdownRenderer;
import nl.michaelmetternich.brxm.markdownimport.markdown.ParsedMarkdown;
import nl.michaelmetternich.brxm.markdownimport.model.DocumentTypeSpec;

/**
 * Creates a document (no {@code id} in the front matter) or updates the one with that id, with the images
 * its image fields refer to. Everything is validated before the first write; images are written before the
 * document, so the document never links to an image that isn't there.
 */
public final class ImportService {

    private final DocumentStore store;
    private final String contentRoot;
    private final String galleryRoot;
    private final FieldMapper mapper;

    public ImportService(DocumentStore store, String contentRoot, String galleryRoot, FieldMapper mapper) {
        this.store = store;
        this.contentRoot = trimSlash(contentRoot);
        this.galleryRoot = trimSlash(galleryRoot);
        this.mapper = mapper;
    }

    public ImportResult importMarkdown(String markdown, boolean publish) {
        return importMarkdown(markdown, Map.of(), publish);
    }

    /** {@code files} are the files sent with the Markdown, by the name the front matter refers to them with. */
    public ImportResult importMarkdown(String markdown, Map<String, UploadedFile> files, boolean publish) {
        ParsedMarkdown parsed = FrontMatterParser.parse(markdown);
        ImportRequest request = ImportRequestReader.read(parsed.frontMatter());
        String html = MarkdownRenderer.toHtml(parsed.body());
        try {
            return request.id() == null ? create(request, html, files, publish)
                    : update(request, html, files, publish);
        } catch (DocumentInUseException e) {
            throw new ImportException(409, "document-in-use", e.getMessage());
        }
    }

    private ImportResult create(ImportRequest request, String html, Map<String, UploadedFile> files, boolean publish)
            throws DocumentInUseException {
        if (request.type() == null) {
            throw ImportException.badRequest("missing-type", "Set 'type' in the front matter", "type");
        }
        DocumentTypeSpec type = store.documentType(request.type()).orElseThrow(() ->
                ImportException.badRequest("unknown-type", "Unknown document type " + request.type(), "type"));
        if (request.folder() == null) {
            throw ImportException.badRequest("missing-folder", "Set 'folder' in the front matter", "folder");
        }
        String folder = resolve(request.folder(), contentRoot, "folder");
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
        List<String> warnings = new ArrayList<>();
        List<ImagePlan> plans = planImages(request, fields, files, Optional.empty(), warnings);
        List<ImportedImage> images = new ArrayList<>();
        MappedFields linked = storeImages(fields, plans, images);
        StoredDocument doc = store.create(folder, type.name(), name, displayName, linked, publish);
        return result(doc, true, publish, warnings, images);
    }

    private ImportResult update(ImportRequest request, String html, Map<String, UploadedFile> files, boolean publish)
            throws DocumentInUseException {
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
        if (request.folder() != null && !resolve(request.folder(), contentRoot, "folder").equals(currentFolder)) {
            warnings.add("'folder' is ignored when updating: documents are not moved");
        }
        if (request.name() != null && !request.name().equals(existing.name())) {
            warnings.add("'name' is ignored when updating: documents are not renamed");
        }
        MappedFields fields = mapper.map(type, request.fieldValues(), html, Optional.ofNullable(request.bodyField()));
        checkPublish(existing.path(), publish);
        List<ImagePlan> plans = planImages(request, fields, files, Optional.of(existing), warnings);
        List<ImportedImage> images = new ArrayList<>();
        MappedFields linked = storeImages(fields, plans, images);
        StoredDocument doc = store.update(existing, Optional.ofNullable(request.displayName()), linked, publish);
        return result(doc, false, publish, warnings, images);
    }

    private enum Action { CREATE, REPLACE, REUSE }

    /** What to do for one image field; decided before anything is written. */
    private record ImagePlan(String field, String folder, String name, ImageFile image, Action action,
                             GalleryImage existing) {
    }

    private List<ImagePlan> planImages(ImportRequest request, MappedFields fields, Map<String, UploadedFile> files,
                                       Optional<StoredDocument> document, List<String> warnings) {
        List<ImageFileValue> references = fields.values().stream()
                .filter(ImageFileValue.class::isInstance).map(ImageFileValue.class::cast).toList();
        List<String> unused = new ArrayList<>(files.keySet());
        references.forEach(r -> unused.remove(r.file()));
        unused.stream().sorted().forEach(f -> warnings.add("'" + f + "' was sent but no field refers to it"));
        if (references.isEmpty()) {
            if (request.imageFolder() != null) {
                warnings.add("'imageFolder' is ignored: no image field is set");
            }
            return List.of();
        }
        if (request.imageFolder() == null) {
            throw ImportException.badRequest("missing-image-folder",
                    "Set 'imageFolder' in the front matter: the gallery folder for the image", "imageFolder");
        }
        String folder = resolve(request.imageFolder(), galleryRoot, "imageFolder");
        if (!store.galleryFolderExists(folder)) {
            throw ImportException.badRequest("image-folder-not-found", "Gallery folder not found: " + folder,
                    "imageFolder");
        }
        ImageRules rules = store.imageRules();
        Map<String, ImagePlan> byName = new LinkedHashMap<>();
        List<ImagePlan> plans = new ArrayList<>();
        for (ImageFileValue ref : references) {
            UploadedFile file = files.get(ref.file());
            if (file == null) {
                throw ImportException.badRequest("image-not-sent", "'" + ref.path() + "' refers to '" + ref.file()
                        + "', which was not sent with the request", ref.path());
            }
            ImageFile image = ImageInspector.inspect(ref.path(), ref.file(), file.content(), rules);
            String name = imageName(image.fileName(), ref.path());
            ImagePlan earlier = byName.get(name);
            if (earlier != null) {
                if (!earlier.image().sha256().equals(image.sha256())) {
                    throw ImportException.badRequest("image-name-conflict", "Two different images would both be named '"
                            + name + "' in " + folder, ref.path());
                }
                plans.add(new ImagePlan(ref.path(), folder, name, image, Action.REUSE, null));
                continue;
            }
            ImagePlan plan = plan(ref.path(), folder, name, image, document);
            byName.put(name, plan);
            plans.add(plan);
        }
        return plans;
    }

    private ImagePlan plan(String field, String folder, String name, ImageFile image, Optional<StoredDocument> doc) {
        Optional<GalleryImage> existing = store.findImage(folder, name);
        if (existing.isEmpty()) {
            return new ImagePlan(field, folder, name, image, Action.CREATE, null);
        }
        GalleryImage current = existing.get();
        if (current.sha256().equals(image.sha256())) {
            return new ImagePlan(field, folder, name, image, Action.REUSE, current);
        }
        // A different image with this name: only replace it if it is the one this document already shows, and no
        // other document shows it too (replacing it would change theirs).
        boolean ours = doc.flatMap(d -> store.linkedImage(d, field)).filter(current.id()::equals).isPresent();
        if (!ours) {
            throw new ImportException(409, "image-exists", "A different image named '" + name + "' already exists in "
                    + folder + "; rename the file, or replace the image in the CMS", field);
        }
        if (store.imageLinkedElsewhere(current.id(), doc.get().id())) {
            throw new ImportException(409, "image-shared", "The image '" + name + "' in " + folder
                    + " is also used elsewhere, so it is not replaced; rename the file to add a new image", field);
        }
        return new ImagePlan(field, folder, name, image, Action.REPLACE, current);
    }

    /** Writes the planned images and returns the fields with each image reference replaced by a link. */
    private MappedFields storeImages(MappedFields fields, List<ImagePlan> plans, List<ImportedImage> images) {
        if (plans.isEmpty()) {
            return fields;
        }
        Map<String, String> idByField = new LinkedHashMap<>();
        Map<String, String> idByName = new LinkedHashMap<>();
        for (ImagePlan plan : plans) {
            String path = plan.folder() + "/" + plan.name();
            String id;
            String action;
            switch (plan.action()) {
                case CREATE -> {
                    id = store.createImage(plan.folder(), plan.name(), plan.image());
                    action = "created";
                }
                case REPLACE -> {
                    store.replaceImage(plan.existing(), plan.image());
                    id = plan.existing().id();
                    action = "replaced";
                }
                default -> {
                    id = plan.existing() != null ? plan.existing().id() : idByName.get(plan.name());
                    action = "unchanged";
                }
            }
            idByName.putIfAbsent(plan.name(), id);
            idByField.put(plan.field(), id);
            images.add(new ImportedImage(plan.field(), id, path, action));
        }
        List<FieldValue> values = fields.values().stream()
                .map(v -> v instanceof ImageFileValue f ? new ImageLinkValue(f.path(), idByField.get(f.path())) : v)
                .toList();
        return new MappedFields(values, fields.htmlFieldPath());
    }

    private static String imageName(String fileName, String field) {
        try {
            return NodeNames.validate(fileName);
        } catch (ImportException e) {
            throw ImportException.badRequest("invalid-image-name", "Invalid image file name '" + fileName + "'", field);
        }
    }

    private void checkPublish(String path, boolean publish) {
        if (publish && !store.canPublish(path)) {
            throw new ImportException(403, "publish-not-allowed", "You are not allowed to publish in " + path);
        }
    }

    /** Relative folders are resolved against the root; absolute ones must be inside it. */
    private static String resolve(String folder, String root, String key) {
        for (String segment : folder.split("/")) {
            if (segment.equals("..") || segment.equals(".")) {
                throw ImportException.badRequest("invalid-folder", "Invalid folder: " + folder, key);
            }
        }
        String path = folder.startsWith("/") ? folder : root + "/" + folder;
        path = path.replaceAll("/+", "/");
        if (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        if (!path.equals(root) && !path.startsWith(root + "/")) {
            throw ImportException.badRequest("invalid-folder", "The folder must be inside " + root + ": " + folder, key);
        }
        return path;
    }

    private static String trimSlash(String path) {
        return path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
    }

    private static ImportResult result(StoredDocument doc, boolean created, boolean published, List<String> warnings,
                                       List<ImportedImage> images) {
        return new ImportResult(doc.id(), doc.path(), doc.type(), doc.name(), doc.displayName(),
                created, published, List.copyOf(warnings), List.copyOf(images));
    }
}
