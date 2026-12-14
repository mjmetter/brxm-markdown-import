package nl.michaelmetternich.brxm.markdownimport;

import java.time.ZoneId;

import javax.jcr.Node;
import javax.jcr.RepositoryException;
import javax.jcr.Session;

import com.fasterxml.jackson.jakarta.rs.json.JacksonJsonProvider;
import org.onehippo.repository.jaxrs.CXFRepositoryJaxrsEndpoint;
import org.onehippo.repository.jaxrs.RepositoryJaxrsEndpoint;
import org.onehippo.repository.jaxrs.RepositoryJaxrsService;
import org.onehippo.repository.modules.ConfigurableDaemonModule;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import nl.michaelmetternich.brxm.markdownimport.jcr.ImageSettings;
import nl.michaelmetternich.brxm.markdownimport.jcr.JcrDocumentStore;
import nl.michaelmetternich.brxm.markdownimport.mapping.FieldMapper;
import nl.michaelmetternich.brxm.markdownimport.rest.MarkdownImportResource;
import nl.michaelmetternich.brxm.markdownimport.rest.RequestSession;
import nl.michaelmetternich.brxm.markdownimport.rest.SessionExposingInvoker;

/** Registers the REST endpoint in the CMS at startup; see hcm-config/markdown-import-module.yaml. */
public class MarkdownImportModule implements ConfigurableDaemonModule {

    private static final Logger log = LoggerFactory.getLogger(MarkdownImportModule.class);

    private String address = "/markdown-import";
    private String contentRoot = "/content/documents";
    private String galleryRoot = "/content/gallery";
    private String permission = "hippo:author";

    @Override
    public void configure(Node moduleConfig) throws RepositoryException {
        address = RepositoryJaxrsEndpoint.qualifiedAddress(read(moduleConfig, "jaxrs.endpoint.address", address));
        contentRoot = read(moduleConfig, "content.root", contentRoot);
        galleryRoot = read(moduleConfig, "gallery.root", galleryRoot);
        permission = read(moduleConfig, "authorization.permission", permission);
    }

    @Override
    public void initialize(Session session) {
        FieldMapper mapper = new FieldMapper(ZoneId.systemDefault());
        // Read with the module's own session: authors may not be able to read /hippo:configuration.
        // Changes to the CMS's image settings take effect after a restart.
        ImageSettings imageSettings = ImageSettings.read(session);
        MarkdownImportResource.Importer importer = (markdown, files, publish) ->
                new ImportService(new JcrDocumentStore(RequestSession.current(), imageSettings), contentRoot,
                        galleryRoot, mapper).importMarkdown(markdown, files, publish);
        RepositoryJaxrsService.addEndpoint(new CXFRepositoryJaxrsEndpoint(address)
                .invoker(new SessionExposingInvoker(contentRoot, permission))
                .singleton(new MarkdownImportResource(importer))
                .singleton(new JacksonJsonProvider()));
        log.info("Markdown import endpoint registered at {}", address);
    }

    @Override
    public void shutdown() {
        RepositoryJaxrsService.removeEndpoint(address);
    }

    private static String read(Node config, String name, String defaultValue) throws RepositoryException {
        return config != null && config.hasProperty(name) ? config.getProperty(name).getString() : defaultValue;
    }
}
