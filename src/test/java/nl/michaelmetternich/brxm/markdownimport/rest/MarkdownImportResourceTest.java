package nl.michaelmetternich.brxm.markdownimport.rest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import jakarta.ws.rs.core.Response;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

import nl.michaelmetternich.brxm.markdownimport.ImportException;
import nl.michaelmetternich.brxm.markdownimport.ImportResult;

class MarkdownImportResourceTest {

    private static ImportResult result(boolean created) {
        return new ImportResult("id-1", "/content/documents/a/b", "website:article", "b", "B", created, false,
                List.of(), List.of());
    }

    @Test
    void createdMapsTo201WithJson() throws Exception {
        Response response = new MarkdownImportResource((md, files, publish) -> result(true)).importDocument("x", false);
        assertEquals(201, response.getStatus());
        String json = new ObjectMapper().writeValueAsString(response.getEntity());
        assertTrue(json.contains("\"id\":\"id-1\""));
        assertTrue(json.contains("\"created\":true"));
        assertTrue(json.contains("\"warnings\":[]"));
    }

    @Test
    void updatedMapsTo200() {
        Response response = new MarkdownImportResource((md, files, publish) -> result(false)).importDocument("x", false);
        assertEquals(200, response.getStatus());
        assertFalse(((ImportResult) response.getEntity()).created());
    }

    @Test
    void passesBodyAndPublishFlag() {
        String[] seen = new String[1];
        new MarkdownImportResource((md, files, publish) -> {
            seen[0] = md + publish;
            return result(true);
        }).importDocument("body", true);
        assertEquals("bodytrue", seen[0]);
    }

    @Test
    void importExceptionMapsToStatusAndErrorJson() throws Exception {
        Response response = new MarkdownImportResource((md, files, publish) -> {
            throw new ImportException(409, "name-exists", "exists", "name");
        }).importDocument("x", false);
        assertEquals(409, response.getStatus());
        assertEquals("{\"status\":409,\"code\":\"name-exists\",\"message\":\"exists\",\"field\":\"name\"}",
                new ObjectMapper().writeValueAsString(response.getEntity()));
    }

    @Test
    void repositoryExceptionMapsTo500() {
        Response response = new MarkdownImportResource((md, files, publish) -> {
            throw new IllegalStateException("boom");
        }).importDocument("x", false);
        assertEquals(500, response.getStatus());
        ErrorResponse error = (ErrorResponse) response.getEntity();
        assertEquals("repository-error", error.code());
        assertFalse(error.message().contains("boom"), "internal details stay in the log");
    }

    // --- multipart: the Markdown and its images in one request ---

    private static org.apache.cxf.jaxrs.ext.multipart.Attachment part(String name, String fileName, byte[] content) {
        String disposition = "form-data; name=\"" + name + "\"" + (fileName == null ? "" : "; filename=\"" + fileName + "\"");
        return new org.apache.cxf.jaxrs.ext.multipart.Attachment(name, new java.io.ByteArrayInputStream(content),
                new org.apache.cxf.jaxrs.ext.multipart.ContentDisposition(disposition));
    }

    private static org.apache.cxf.jaxrs.ext.multipart.MultipartBody body(
            org.apache.cxf.jaxrs.ext.multipart.Attachment... parts) {
        return new org.apache.cxf.jaxrs.ext.multipart.MultipartBody(List.of(parts));
    }

    private static final byte[] MD = "---\ntitle: x\n---\n".getBytes(java.nio.charset.StandardCharsets.UTF_8);

    @Test
    void multipartPassesTheMarkdownAndFilesByTheirReference() {
        java.util.concurrent.atomic.AtomicReference<java.util.Map<String, nl.michaelmetternich.brxm.markdownimport.image.UploadedFile>> seen =
                new java.util.concurrent.atomic.AtomicReference<>();
        java.util.concurrent.atomic.AtomicReference<String> markdown = new java.util.concurrent.atomic.AtomicReference<>();
        Response response = new MarkdownImportResource((md, files, publish) -> {
            markdown.set(md);
            seen.set(files);
            return result(true);
        }).importWithFiles(body(part("markdown", "a.md", MD), part("file", "images/hero.png", new byte[] {1, 2})),
                "md-import", false);
        assertEquals(201, response.getStatus());
        assertEquals("---\ntitle: x\n---\n", markdown.get());
        assertEquals(java.util.Set.of("images/hero.png"), seen.get().keySet());
        org.junit.jupiter.api.Assertions.assertArrayEquals(new byte[] {1, 2}, seen.get().get("images/hero.png").content());
    }

    private static ErrorResponse multipartError(org.apache.cxf.jaxrs.ext.multipart.MultipartBody body, String header) {
        Response response = new MarkdownImportResource((md, files, publish) -> {
            throw new AssertionError("must not import");
        }).importWithFiles(body, header, false);
        assertEquals(400, response.getStatus());
        return (ErrorResponse) response.getEntity();
    }

    @Test
    void multipartNeedsTheHeaderSoABrowserFormOnAnotherSiteCannotSendIt() {
        assertEquals("missing-header", multipartError(body(part("markdown", "a.md", MD)), null).code());
        assertEquals("missing-header", multipartError(body(part("markdown", "a.md", MD)), " ").code());
    }

    @Test
    void multipartRejectsMalformedRequests() {
        assertEquals("invalid-request", multipartError(body(part("file", "a.png", new byte[1])), "x").code());
        assertEquals("invalid-request", multipartError(body(part("markdown", "a.md", MD),
                part("file", null, new byte[1])), "x").code());
        assertEquals("invalid-request", multipartError(body(part("markdown", "a.md", MD),
                part("file", "a.png", new byte[1]), part("file", "a.png", new byte[1])), "x").code());
        assertEquals("invalid-request", multipartError(body(part("markdown", "a.md", MD),
                part("other", null, new byte[1])), "x").code());
    }
}
