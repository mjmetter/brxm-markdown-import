package nl.michaelmetternich.brxm.markdownimport;

import nl.michaelmetternich.brxm.markdownimport.image.GalleryImage;
import nl.michaelmetternich.brxm.markdownimport.image.ImageFile;
import nl.michaelmetternich.brxm.markdownimport.image.ImageInspector;
import nl.michaelmetternich.brxm.markdownimport.image.ImageRules;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import nl.michaelmetternich.brxm.markdownimport.mapping.MappedFields;
import nl.michaelmetternich.brxm.markdownimport.model.DocumentTypeSpec;
import nl.michaelmetternich.brxm.markdownimport.model.FieldKind;
import nl.michaelmetternich.brxm.markdownimport.model.FieldSpec;

/** In-memory store for tests. */
class FakeDocumentStore implements DocumentStore {

    static final DocumentTypeSpec ARTICLE = new DocumentTypeSpec("website:article", "website", List.of(
            new FieldSpec("website:title", FieldKind.STRING, false),
            new FieldSpec("website:introduction", FieldKind.STRING, false),
            new FieldSpec("website:content", FieldKind.HTML, false),
            new FieldSpec("website:image", FieldKind.IMAGE_LINK, false)));

    final Map<String, DocumentTypeSpec> types = new HashMap<>(Map.of(ARTICLE.name(), ARTICLE));
    final Set<String> folders = new HashSet<>(Set.of("/content/documents/website/articles"));
    final Map<String, StoredDocument> documents = new HashMap<>();
    final List<String> calls = new ArrayList<>();
    final List<MappedFields> written = new ArrayList<>();
    boolean canPublish = true;
    String inUseBy;
    boolean lastPublish;
    Optional<String> lastDisplayName = Optional.empty();

    final Set<String> galleryFolders = new HashSet<>(Set.of("/content/gallery/website"));
    final Map<String, GalleryImage> images = new HashMap<>();
    /** Image currently linked, by document id + "|" + field. */
    final Map<String, String> links = new HashMap<>();
    ImageRules rules = ImageRules.DEFAULT;

    GalleryImage addImage(String folder, String name, byte[] content) {
        GalleryImage image = new GalleryImage(UUID.randomUUID().toString(), folder + "/" + name,
                ImageInspector.sha256(content));
        images.put(image.path(), image);
        return image;
    }

    StoredDocument add(String folder, String name, String displayName) {
        StoredDocument doc = new StoredDocument(UUID.randomUUID().toString(), folder + "/" + name,
                ARTICLE.name(), name, displayName);
        documents.put(doc.id(), doc);
        return doc;
    }

    @Override
    public Optional<DocumentTypeSpec> documentType(String type) {
        return Optional.ofNullable(types.get(type));
    }

    @Override
    public boolean folderExists(String folderPath) {
        return folders.contains(folderPath);
    }

    @Override
    public boolean exists(String folderPath, String name) {
        return documents.values().stream().anyMatch(d -> d.path().equals(folderPath + "/" + name));
    }

    @Override
    public Optional<StoredDocument> findById(String id) {
        return Optional.ofNullable(documents.get(id));
    }

    @Override
    public boolean canPublish(String path) {
        return canPublish;
    }

    @Override
    public StoredDocument create(String folderPath, String type, String name, String displayName,
                                 MappedFields fields, boolean publish) throws DocumentInUseException {
        calls.add("create");
        StoredDocument doc = new StoredDocument(UUID.randomUUID().toString(), folderPath + "/" + name, type, name,
                displayName);
        documents.put(doc.id(), doc);
        written.add(fields);
        lastPublish = publish;
        return doc;
    }

    @Override
    public ImageRules imageRules() {
        return rules;
    }

    @Override
    public boolean galleryFolderExists(String folderPath) {
        return galleryFolders.contains(folderPath);
    }

    @Override
    public Optional<GalleryImage> findImage(String folderPath, String name) {
        return Optional.ofNullable(images.get(folderPath + "/" + name));
    }

    @Override
    public Optional<String> linkedImage(StoredDocument document, String fieldPath) {
        return Optional.ofNullable(links.get(document.id() + "|" + fieldPath));
    }

    /** Image ids that something other than the importing document links to. */
    final Set<String> sharedImages = new HashSet<>();

    @Override
    public boolean imageLinkedElsewhere(String imageId, String documentId) {
        return sharedImages.contains(imageId);
    }

    @Override
    public String createImage(String folderPath, String name, ImageFile image) {
        calls.add("createImage " + folderPath + "/" + name);
        GalleryImage created = new GalleryImage(UUID.randomUUID().toString(), folderPath + "/" + name, image.sha256());
        images.put(created.path(), created);
        return created.id();
    }

    @Override
    public void replaceImage(GalleryImage existing, ImageFile image) {
        calls.add("replaceImage " + existing.path());
        images.put(existing.path(), new GalleryImage(existing.id(), existing.path(), image.sha256()));
    }

    @Override
    public StoredDocument update(StoredDocument document, Optional<String> displayName, MappedFields fields,
                                 boolean publish) throws DocumentInUseException {
        if (inUseBy != null) {
            throw new DocumentInUseException(inUseBy);
        }
        calls.add("update");
        written.add(fields);
        lastPublish = publish;
        lastDisplayName = displayName;
        return displayName.map(n -> new StoredDocument(document.id(), document.path(), document.type(),
                document.name(), n)).orElse(document);
    }
}
