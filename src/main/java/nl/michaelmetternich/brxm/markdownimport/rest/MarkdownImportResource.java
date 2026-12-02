package nl.michaelmetternich.brxm.markdownimport.rest;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import nl.michaelmetternich.brxm.markdownimport.ImportException;
import nl.michaelmetternich.brxm.markdownimport.ImportResult;

@Path("/documents")
public class MarkdownImportResource {

    private static final Logger log = LoggerFactory.getLogger(MarkdownImportResource.class);

    /** Runs one import as the user of the current request. */
    @FunctionalInterface
    public interface Importer {
        ImportResult run(String markdown, boolean publish);
    }

    private final Importer importer;

    public MarkdownImportResource(Importer importer) {
        this.importer = importer;
    }

    @POST
    @Consumes({"text/markdown", "text/plain"})
    @Produces(MediaType.APPLICATION_JSON)
    public Response importDocument(String body, @QueryParam("publish") @DefaultValue("false") boolean publish) {
        try {
            ImportResult result = importer.run(body == null ? "" : body, publish);
            return Response.status(result.created() ? 201 : 200).entity(result).build();
        } catch (ImportException e) {
            if (e.status() >= 500) {
                log.error("Markdown import failed: {}", e.getMessage(), e);
            }
            return error(e.status(), e.code(), e.getMessage(), e.field());
        } catch (RuntimeException e) {
            log.error("Markdown import failed", e);
            return error(500, "repository-error", "The import failed; see the CMS log", null);
        }
    }

    private static Response error(int status, String code, String message, String field) {
        return Response.status(status).type(MediaType.APPLICATION_JSON)
                .entity(new ErrorResponse(status, code, message, field)).build();
    }
}
