package nl.michaelmetternich.brxm.markdownimport.jcr;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.Serializable;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import javax.jcr.Item;
import javax.jcr.ItemNotFoundException;
import javax.jcr.Node;
import javax.jcr.NodeIterator;
import javax.jcr.RepositoryException;
import javax.jcr.Session;
import javax.jcr.nodetype.NodeDefinition;
import javax.jcr.nodetype.NodeType;
import javax.jcr.query.Query;

import org.hippoecm.frontend.editor.plugins.resource.ResourceHelper;
import org.hippoecm.frontend.plugins.gallery.imageutil.ImageBinary;
import org.hippoecm.frontend.plugins.gallery.model.GalleryException;
import org.hippoecm.frontend.plugins.gallery.processor.ScalingGalleryProcessor;
import org.hippoecm.repository.api.Document;
import org.hippoecm.repository.api.HippoNode;
import org.hippoecm.repository.api.HippoWorkspace;
import org.hippoecm.repository.api.WorkflowException;
import org.hippoecm.repository.api.WorkflowManager;
import org.hippoecm.repository.gallery.GalleryWorkflow;
import org.hippoecm.repository.standardworkflow.DefaultWorkflow;
import org.hippoecm.repository.standardworkflow.FolderWorkflow;
import org.onehippo.cms7.services.HippoServiceRegistry;
import org.onehippo.cms7.services.contenttype.ContentType;
import org.onehippo.cms7.services.contenttype.ContentTypeService;
import org.onehippo.repository.documentworkflow.DocumentWorkflow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import nl.michaelmetternich.brxm.markdownimport.DocumentInUseException;
import nl.michaelmetternich.brxm.markdownimport.DocumentStore;
import nl.michaelmetternich.brxm.markdownimport.ImportException;
import nl.michaelmetternich.brxm.markdownimport.StoredDocument;
import nl.michaelmetternich.brxm.markdownimport.image.GalleryImage;
import nl.michaelmetternich.brxm.markdownimport.image.ImageFile;
import nl.michaelmetternich.brxm.markdownimport.image.ImageRules;
import nl.michaelmetternich.brxm.markdownimport.mapping.FieldValue.*;
import nl.michaelmetternich.brxm.markdownimport.mapping.FieldValue;
import nl.michaelmetternich.brxm.markdownimport.mapping.MappedFields;
import nl.michaelmetternich.brxm.markdownimport.model.DocumentTypeSpec;

/**
 * {@link DocumentStore} on the JCR session of the request's user. Documents are only created and changed
 * through the workflow API: the draft returned by {@code obtainEditableInstance} is edited and committed
 * exactly as the CMS editor does; handles and the unpublished/published variants are never touched directly.
 */
public final class JcrDocumentStore implements DocumentStore {

    private static final Logger log = LoggerFactory.getLogger(JcrDocumentStore.class);

    private static final String HANDLE = "hippo:handle";
    private static final String FOLDER = "hippostd:folder";
    private static final String HTML = "hippostd:html";
    private static final String HTML_CONTENT = "hippostd:content";
    private static final String PUBLISH_PERMISSION = "hippo:editor";
    private static final String IMAGE_GALLERY = "hippogallery:stdImageGallery";
    private static final String IMAGE_SET = "hippogallery:imageset";
    private static final String GALLERY_IMAGE = "hippogallery:image";
    private static final String ORIGINAL = "hippogallery:original";
    private static final String IMAGE_LINK = "hippogallerypicker:imagelink";
    private static final String DOCBASE = "hippo:docbase";
    private static final String EMPTY_DOCBASE = "cafebabe-cafe-babe-cafe-babecafebabe";

    private final Session session;
    private final ImageSettings imageSettings;

    public JcrDocumentStore(Session session) {
        this(session, ImageSettings.DEFAULT);
    }

    public JcrDocumentStore(Session session, ImageSettings imageSettings) {
        this.session = session;
        this.imageSettings = imageSettings;
    }

    @Override
    public Optional<DocumentTypeSpec> documentType(String type) {
        try {
            ContentTypeService service = HippoServiceRegistry.getService(ContentTypeService.class);
            if (service == null) {
                throw new IllegalStateException("The content type service is not available");
            }
            ContentType contentType = service.getContentTypes().getType(type);
            return contentType == null || !contentType.isDocumentType()
                    ? Optional.empty() : Optional.of(ContentTypeSpecs.from(contentType));
        } catch (RepositoryException e) {
            throw failure(e);
        }
    }

    @Override
    public boolean folderExists(String folderPath) {
        try {
            return session.nodeExists(folderPath) && session.getNode(folderPath).isNodeType(FOLDER);
        } catch (RepositoryException e) {
            throw failure(e);
        }
    }

    @Override
    public boolean exists(String folderPath, String name) {
        try {
            return session.nodeExists(folderPath + "/" + name);
        } catch (RepositoryException e) {
            throw failure(e);
        }
    }

    @Override
    public Optional<StoredDocument> findById(String id) {
        try {
            Node handle;
            try {
                handle = session.getNodeByIdentifier(id);
            } catch (ItemNotFoundException e) {
                return Optional.empty();
            }
            if (!handle.isNodeType(HANDLE) || !handle.hasNode(handle.getName())) {
                return Optional.empty();
            }
            return Optional.of(describe(handle));
        } catch (RepositoryException e) {
            throw failure(e);
        }
    }

    @Override
    public boolean canPublish(String path) {
        try {
            return session.hasPermission(path, PUBLISH_PERMISSION);
        } catch (RepositoryException e) {
            throw failure(e);
        }
    }

    @Override
    public StoredDocument create(String folderPath, String type, String name, String displayName,
                                 MappedFields fields, boolean publish) {
        WorkflowManager workflows;
        Node handle;
        try {
            workflows = workflowManager();
            FolderWorkflow folder = (FolderWorkflow) workflows.getWorkflow("internal", session.getNode(folderPath));
            if (folder == null) {
                throw new ImportException(403, "folder-not-writable", "You cannot add documents to " + folderPath);
            }
            String added = folder.add("new-document", type, name);
            session.refresh(true);
            Node created = session.getNode(added);
            handle = created.isNodeType(HANDLE) ? created : created.getParent();
        } catch (RepositoryException | WorkflowException | IOException e) {
            throw failure(e);
        }
        // From here on a draft exists: if something fails, tell the user where it is.
        String handlePath = "(unknown path)";
        try {
            handlePath = handle.getPath();
            ((DefaultWorkflow) workflows.getWorkflow("core", handle)).setDisplayName(displayName);
            edit(workflows, handle, fields, publish, false);
            return describe(handle);
        } catch (DocumentInUseException | RepositoryException | WorkflowException | IOException | RuntimeException e) {
            log.error("Import into {} failed after the document was created; the draft is left in place",
                    handlePath, e);
            throw new ImportException(500, "repository-error", "The document was created at " + handlePath
                    + " but could not be completed (see the CMS log); delete or finish it in the CMS");
        }
    }

    @Override
    public StoredDocument update(StoredDocument document, Optional<String> displayName,
                                 MappedFields fields, boolean publish) throws DocumentInUseException {
        try {
            WorkflowManager workflows = workflowManager();
            Node handle = session.getNodeByIdentifier(document.id());
            if (displayName.isPresent()) {
                ((DefaultWorkflow) workflows.getWorkflow("core", handle)).setDisplayName(displayName.get());
            }
            edit(workflows, handle, fields, publish, true);
            return describe(handle);
        } catch (RepositoryException | WorkflowException | IOException e) {
            throw failure(e);
        }
    }

    /** Obtains the draft, writes the fields, commits (the document is then in preview) and optionally publishes. */
    private void edit(WorkflowManager workflows, Node handle, MappedFields fields, boolean publish,
                      boolean disposeOnFailure)
            throws RepositoryException, WorkflowException, IOException, DocumentInUseException {
        DocumentWorkflow workflow = (DocumentWorkflow) workflows.getWorkflow("default", handle);
        if (workflow == null) {
            throw new ImportException(403, "workflow-not-available", "You cannot edit " + handle.getPath());
        }
        Map<String, Serializable> hints = workflow.hints();
        if (Boolean.FALSE.equals(hints.get("obtainEditableInstance"))) {
            Object holder = hints.get("inUseBy");
            throw new DocumentInUseException(holder == null ? "another user" : holder.toString());
        }
        try {
            Document draft = workflow.obtainEditableInstance();
            session.refresh(true);
            Node node = draft.getNode(session);
            for (FieldValue value : fields.values()) {
                write(node, value);
            }
            session.save();
            workflow.commitEditableInstance();
        } catch (RepositoryException | WorkflowException | IOException | RuntimeException e) {
            session.refresh(false);
            if (disposeOnFailure) {
                try {
                    workflow.disposeEditableInstance();
                } catch (RepositoryException | WorkflowException | IOException | RuntimeException ignored) {
                    log.warn("Could not dispose the editable instance of {}", handle.getPath(), ignored);
                }
            }
            throw e;
        }
        if (publish) {
            ((DocumentWorkflow) workflows.getWorkflow("default", handle)).publish();
        }
        session.refresh(true);
    }

    @Override
    public ImageRules imageRules() {
        return imageSettings.rules();
    }

    @Override
    public boolean galleryFolderExists(String folderPath) {
        try {
            return session.nodeExists(folderPath) && session.getNode(folderPath).isNodeType(IMAGE_GALLERY);
        } catch (RepositoryException e) {
            throw failure(e);
        }
    }

    @Override
    public Optional<GalleryImage> findImage(String folderPath, String name) {
        try {
            String path = folderPath + "/" + name;
            if (!session.nodeExists(path)) {
                return Optional.empty();
            }
            Node handle = session.getNode(path);
            if (!handle.isNodeType(HANDLE) || !handle.hasNode(name) || !handle.getNode(name).isNodeType(IMAGE_SET)) {
                // Something else has this name: treat it as a different image, never overwrite it.
                return Optional.of(new GalleryImage(handle.getIdentifier(), path, ""));
            }
            return Optional.of(new GalleryImage(handle.getIdentifier(), path, originalSha256(handle.getNode(name))));
        } catch (RepositoryException | IOException e) {
            throw failure(e);
        }
    }

    @Override
    public Optional<String> linkedImage(StoredDocument document, String fieldPath) {
        try {
            Node handle = session.getNodeByIdentifier(document.id());
            Node variant = previewVariant(handle);
            if (variant == null || !variant.hasNode(fieldPath) || !variant.getNode(fieldPath).hasProperty(DOCBASE)) {
                return Optional.empty();
            }
            String docbase = variant.getNode(fieldPath).getProperty(DOCBASE).getString();
            return docbase.isBlank() || docbase.equals(EMPTY_DOCBASE) ? Optional.empty() : Optional.of(docbase);
        } catch (RepositoryException e) {
            throw failure(e);
        }
    }

    @Override
    public boolean imageLinkedElsewhere(String imageId, String documentId) {
        if (!imageId.matches("[0-9a-fA-F-]+")) {
            return true;
        }
        try {
            @SuppressWarnings("deprecation") // XPath is deprecated in JCR 2 but is what the repository indexes best
            Query query = session.getWorkspace().getQueryManager().createQuery(
                    "/jcr:root/content//*[@hippo:docbase = '" + imageId + "']", Query.XPATH);
            for (NodeIterator links = query.execute().getNodes(); links.hasNext(); ) {
                Node handle = handleOf(links.nextNode());
                if (handle == null || !handle.getIdentifier().equals(documentId)) {
                    return true;
                }
            }
            return false;
        } catch (RepositoryException e) {
            throw failure(e);
        }
    }

    private static Node handleOf(Node node) throws RepositoryException {
        for (Node n = node; n.getDepth() > 0; n = n.getParent()) {
            if (n.isNodeType(HANDLE)) {
                return n;
            }
        }
        return null;
    }

    @Override
    public String createImage(String folderPath, String name, ImageFile image) {
        Node handle;
        try {
            Node folder = session.getNode(folderPath);
            GalleryWorkflow workflow = (GalleryWorkflow) workflowManager().getWorkflow("gallery", folder);
            if (workflow == null) {
                throw new ImportException(403, "image-folder-not-writable", "You cannot add images to " + folderPath,
                        "imageFolder");
            }
            Document item = workflow.createGalleryItem(name, galleryType(folder), image.fileName());
            session.refresh(true);
            Node created = item.getNode(session);
            handle = created.isNodeType(HANDLE) ? created : created.getParent();
        } catch (RepositoryException | WorkflowException | IOException e) {
            throw failure(e);
        }
        String handlePath = "(unknown path)";
        try {
            handlePath = handle.getPath();
            writeImage(handle.getNode(handle.getName()), image);
            return handle.getIdentifier();
        } catch (RepositoryException | GalleryException | RuntimeException e) {
            log.error("Storing the image {} failed; removing the empty image", handlePath, e);
            removeQuietly(handle);
            throw new ImportException(500, "repository-error", "The image could not be stored (see the CMS log)");
        }
    }

    @Override
    public void replaceImage(GalleryImage existing, ImageFile image) {
        try {
            Node handle = session.getNodeByIdentifier(existing.id());
            writeImage(handle.getNode(handle.getName()), image);
        } catch (RepositoryException | GalleryException | RuntimeException e) {
            try {
                session.refresh(false);
            } catch (RepositoryException ignored) {
                // the error below is what matters
            }
            log.error("Replacing the image {} failed", existing.path(), e);
            throw new ImportException(500, "repository-error", "The image could not be replaced (see the CMS log)");
        }
    }

    /**
     * Writes the original and every variant (thumbnail, custom sizes) the way the CMS upload does
     * ({@code AbstractGalleryProcessor.makeImage}), with the CMS's own scaling. makeImage itself can't be used here:
     * it finds the variants through the editor's type store, which needs a CMS UI (Wicket) session that a REST
     * request doesn't have. The variants are read from the JCR node type instead.
     */
    private void writeImage(Node imageSet, ImageFile image) throws RepositoryException, GalleryException {
        ScalingGalleryProcessor processor = imageSettings.processor();
        Node original = primaryChild(imageSet);
        ImageBinary binary = new ImageBinary(imageSet, new ByteArrayInputStream(image.content()), image.fileName(),
                image.mimeType());
        try {
            String mimeType = binary.getMimeType();
            String fileName = binary.getFileName();
            ResourceHelper.setDefaultResourceProperties(original, mimeType, binary, fileName);
            processor.initGalleryNode(imageSet, binary.getStream(), mimeType, fileName);
            Calendar modified = original.getProperty("jcr:lastModified").getDate();
            processor.initGalleryResource(original, binary.getStream(), mimeType, fileName, modified);
            for (Map.Entry<String, String> variant : variants(imageSet, original.getName()).entrySet()) {
                Node node = imageSet.hasNode(variant.getKey()) ? imageSet.getNode(variant.getKey())
                        : imageSet.addNode(variant.getKey(), variant.getValue());
                processor.initGalleryResource(node, binary.getStream(), mimeType, fileName, modified);
            }
        } finally {
            binary.dispose();
        }
        session.save();
    }

    /** The node the imageset type names as its primary item: the original. */
    private static Node primaryChild(Node imageSet) throws RepositoryException, GalleryException {
        List<NodeType> types = new ArrayList<>();
        types.add(imageSet.getPrimaryNodeType());
        types.addAll(List.of(imageSet.getPrimaryNodeType().getSupertypes()));
        for (NodeType type : types) {
            String name = type.getPrimaryItemName();
            if (name != null && imageSet.hasNode(name)) {
                return imageSet.getNode(name);
            }
        }
        throw new GalleryException("No original image node in " + imageSet.getPath());
    }

    /**
     * The variants to (re)generate, name to node type: every named child of type hippogallery:image the imageset
     * type declares, plus image children it already has; the original excluded.
     */
    private static Map<String, String> variants(Node imageSet, String originalName) throws RepositoryException {
        Map<String, String> variants = new LinkedHashMap<>();
        for (NodeDefinition child : imageSet.getPrimaryNodeType().getChildNodeDefinitions()) {
            if ("*".equals(child.getName())) {
                continue;
            }
            for (NodeType required : child.getRequiredPrimaryTypes()) {
                if (required.isNodeType(GALLERY_IMAGE)) {
                    NodeType type = child.getDefaultPrimaryType();
                    variants.put(child.getName(), (type != null ? type : required).getName());
                    break;
                }
            }
        }
        for (NodeIterator children = imageSet.getNodes(); children.hasNext(); ) {
            Node child = children.nextNode();
            if (child.isNodeType(GALLERY_IMAGE)) {
                variants.putIfAbsent(child.getName(), child.getPrimaryNodeType().getName());
            }
        }
        variants.remove(originalName);
        return variants;
    }

    private static String galleryType(Node folder) throws RepositoryException {
        if (folder.hasProperty("hippostd:gallerytype")) {
            javax.jcr.Value[] types = folder.getProperty("hippostd:gallerytype").getValues();
            if (types.length > 0) {
                return types[0].getString();
            }
        }
        return IMAGE_SET;
    }

    private static String originalSha256(Node imageSet) throws RepositoryException, IOException {
        Node original = null;
        if (imageSet.hasNode(ORIGINAL)) {
            original = imageSet.getNode(ORIGINAL);
        } else {
            Item primary = imageSet.getPrimaryItem();
            if (primary.isNode()) {
                original = (Node) primary;
            }
        }
        if (original == null || !original.hasProperty("jcr:data")) {
            return "";
        }
        try (InputStream in = original.getProperty("jcr:data").getBinary().getStream();
             DigestInputStream digest = new DigestInputStream(in, MessageDigest.getInstance("SHA-256"))) {
            digest.transferTo(java.io.OutputStream.nullOutputStream());
            return HexFormat.of().formatHex(digest.getMessageDigest().digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The variant the editor shows: unpublished if there is one, else published, else the draft. */
    private static Node previewVariant(Node handle) throws RepositoryException {
        Node fallback = null;
        for (NodeIterator it = handle.getNodes(handle.getName()); it.hasNext(); ) {
            Node v = it.nextNode();
            String state = v.hasProperty("hippostd:state") ? v.getProperty("hippostd:state").getString() : "";
            if (state.equals("unpublished")) {
                return v;
            }
            if (fallback == null || state.equals("published")) {
                fallback = v;
            }
        }
        return fallback;
    }

    private void removeQuietly(Node handle) {
        try {
            session.refresh(false);
            handle.remove();
            session.save();
        } catch (RepositoryException | RuntimeException e) {
            log.warn("Could not remove the incomplete image; delete it in the CMS", e);
        }
    }

    private WorkflowManager workflowManager() throws RepositoryException {
        return ((HippoWorkspace) session.getWorkspace()).getWorkflowManager();
    }

    private static void write(Node node, FieldValue value) throws RepositoryException {
        String path = value.path();
        if (value instanceof StringValue v) {
            node.setProperty(path, v.value());
        } else if (value instanceof StringListValue v) {
            node.setProperty(path, v.values().toArray(new String[0]));
        } else if (value instanceof DateValue v) {
            node.setProperty(path, v.value());
        } else if (value instanceof BooleanValue v) {
            node.setProperty(path, v.value());
        } else if (value instanceof LongValue v) {
            node.setProperty(path, v.value());
        } else if (value instanceof DoubleValue v) {
            node.setProperty(path, v.value());
        } else if (value instanceof ImageLinkValue v) {
            Node link = node.hasNode(path) ? node.getNode(path) : node.addNode(path, IMAGE_LINK);
            link.setProperty(DOCBASE, v.imageId());
            for (String empty : new String[] {"hippo:facets", "hippo:modes", "hippo:values"}) {
                if (!link.hasProperty(empty)) {
                    link.setProperty(empty, new String[0]);
                }
            }
        } else if (value instanceof HtmlValue v) {
            Node html = node.hasNode(path) ? node.getNode(path) : node.addNode(path, HTML);
            html.setProperty(HTML_CONTENT, RichTextFilter.filter(v.html()));
        } else {
            throw new IllegalArgumentException("Unsupported value " + value);
        }
    }

    private StoredDocument describe(Node handle) throws RepositoryException {
        Node variant = handle.getNode(handle.getName());
        String displayName = handle instanceof HippoNode hippo ? hippo.getDisplayName() : handle.getName();
        return new StoredDocument(handle.getIdentifier(), handle.getPath(), variant.getPrimaryNodeType().getName(),
                handle.getName(), displayName);
    }

    private static ImportException failure(Exception e) {
        log.error("Repository error during Markdown import", e);
        return new ImportException(500, "repository-error", "Repository error; see the CMS log");
    }
}
