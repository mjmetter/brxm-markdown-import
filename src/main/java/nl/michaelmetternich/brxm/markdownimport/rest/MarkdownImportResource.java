package nl.michaelmetternich.brxm.markdownimport.rest;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import org.apache.cxf.jaxrs.ext.multipart.Attachment;
import org.apache.cxf.jaxrs.ext.multipart.ContentDisposition;
import org.apache.cxf.jaxrs.ext.multipart.MultipartBody;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import nl.michaelmetternich.brxm.markdownimport.ImportException;
import nl.michaelmetternich.brxm.markdownimport.ImportResult;
import nl.michaelmetternich.brxm.markdownimport.image.UploadedFile;

@Path("/documents")
public class MarkdownImportResource {

    private static final Logger log = LoggerFactory.getLogger(MarkdownImportResource.class);

    /**
     * Required on multipart requests. A browser can send a multipart form to another site without asking
     * first, carrying cached credentials; it can't add a custom header without the server agreeing (CORS),
     * and this endpoint never agrees. The plain {@code text/markdown} request is safe without it for the
     * same reason.
     */
    public static final String REQUESTED_BY = "X-Requested-By";

    /** Hard limit while reading a part; the CMS's image rules are checked after that, and are lower. */
    static final int MAX_PART_BYTES = 32 * 1024 * 1024;

    /** Runs one import as the user of the current request. */
    @FunctionalInterface
    public interface Importer {
        ImportResult run(String markdown, Map<String, UploadedFile> files, boolean publish);
    }

    private final Importer importer;

    public MarkdownImportResource(Importer importer) {
        this.importer = importer;
    }

    @POST
    @Consumes({"text/markdown", "text/plain"})
    @Produces(MediaType.APPLICATION_JSON)
    public Response importDocument(String body, @QueryParam("publish") @DefaultValue("false") boolean publish) {
        return respond(() -> importer.run(body == null ? "" : body, Map.of(), publish));
    }

    /** The Markdown in a part named {@code markdown}; each image in a part named {@code file}, whose filename
     * is the reference the front matter uses (e.g. {@code images/hero.png}). */
    @POST
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Produces(MediaType.APPLICATION_JSON)
    public Response importWithFiles(MultipartBody body, @HeaderParam(REQUESTED_BY) String requestedBy,
                                    @QueryParam("publish") @DefaultValue("false") boolean publish) {
        return respond(() -> {
            if (requestedBy == null || requestedBy.isBlank()) {
                throw ImportException.badRequest("missing-header", "Multipart requests need the " + REQUESTED_BY
                        + " header");
            }
            String markdown = null;
            Map<String, UploadedFile> files = new LinkedHashMap<>();
            for (Attachment part : body == null ? java.util.List.<Attachment>of() : body.getAllAttachments()) {
                ContentDisposition disposition = part.getContentDisposition();
                String name = disposition == null ? null : disposition.getParameter("name");
                if ("markdown".equals(name)) {
                    if (markdown != null) {
                        throw ImportException.badRequest("invalid-request", "Send one 'markdown' part");
                    }
                    markdown = new String(read(part, "markdown"), StandardCharsets.UTF_8);
                } else if ("file".equals(name)) {
                    String fileName = disposition.getParameter("filename");
                    if (fileName == null || fileName.isBlank()) {
                        throw ImportException.badRequest("invalid-request", "A 'file' part needs a filename");
                    }
                    if (files.containsKey(fileName)) {
                        throw ImportException.badRequest("invalid-request", "'" + fileName + "' was sent twice");
                    }
                    files.put(fileName, new UploadedFile(fileName, read(part, fileName)));
                } else {
                    throw ImportException.badRequest("invalid-request",
                            "Unexpected part '" + name + "'; send 'markdown' and 'file' parts");
                }
            }
            if (markdown == null) {
                throw ImportException.badRequest("invalid-request", "The 'markdown' part is missing");
            }
            return importer.run(markdown, files, publish);
        });
    }

    private Response respond(Supplier<ImportResult> run) {
        try {
            ImportResult result = run.get();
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

    private static byte[] read(Attachment part, String what) {
        try (InputStream in = part.getDataHandler().getInputStream()) {
            byte[] content = in.readNBytes(MAX_PART_BYTES + 1);
            if (content.length > MAX_PART_BYTES) {
                throw new ImportException(413, "too-large", "'" + what + "' is larger than " + MAX_PART_BYTES + " bytes");
            }
            return content;
        } catch (IOException e) {
            throw ImportException.badRequest("invalid-request", "Could not read '" + what + "'");
        }
    }

    private static Response error(int status, String code, String message, String field) {
        return Response.status(status).type(MediaType.APPLICATION_JSON)
                .entity(new ErrorResponse(status, code, message, field)).build();
    }
}
