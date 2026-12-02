package nl.michaelmetternich.brxm.markdownimport.jcr;

import java.io.IOException;
import java.io.Serializable;
import java.util.Map;
import java.util.Optional;

import javax.jcr.ItemNotFoundException;
import javax.jcr.Node;
import javax.jcr.RepositoryException;
import javax.jcr.Session;

import org.hippoecm.repository.api.Document;
import org.hippoecm.repository.api.HippoNode;
import org.hippoecm.repository.api.HippoWorkspace;
import org.hippoecm.repository.api.WorkflowException;
import org.hippoecm.repository.api.WorkflowManager;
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
import nl.michaelmetternich.brxm.markdownimport.mapping.FieldValue;
import nl.michaelmetternich.brxm.markdownimport.mapping.FieldValue.*;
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

    private final Session session;

    public JcrDocumentStore(Session session) {
        this.session = session;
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
