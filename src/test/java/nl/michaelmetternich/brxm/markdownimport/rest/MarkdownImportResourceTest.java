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
                List.of());
    }

    @Test
    void createdMapsTo201WithJson() throws Exception {
        Response response = new MarkdownImportResource((md, publish) -> result(true)).importDocument("x", false);
        assertEquals(201, response.getStatus());
        String json = new ObjectMapper().writeValueAsString(response.getEntity());
        assertTrue(json.contains("\"id\":\"id-1\""));
        assertTrue(json.contains("\"created\":true"));
        assertTrue(json.contains("\"warnings\":[]"));
    }

    @Test
    void updatedMapsTo200() {
        Response response = new MarkdownImportResource((md, publish) -> result(false)).importDocument("x", false);
        assertEquals(200, response.getStatus());
        assertFalse(((ImportResult) response.getEntity()).created());
    }

    @Test
    void passesBodyAndPublishFlag() {
        String[] seen = new String[1];
        new MarkdownImportResource((md, publish) -> {
            seen[0] = md + publish;
            return result(true);
        }).importDocument("body", true);
        assertEquals("bodytrue", seen[0]);
    }

    @Test
    void importExceptionMapsToStatusAndErrorJson() throws Exception {
        Response response = new MarkdownImportResource((md, publish) -> {
            throw new ImportException(409, "name-exists", "exists", "name");
        }).importDocument("x", false);
        assertEquals(409, response.getStatus());
        assertEquals("{\"status\":409,\"code\":\"name-exists\",\"message\":\"exists\",\"field\":\"name\"}",
                new ObjectMapper().writeValueAsString(response.getEntity()));
    }

    @Test
    void repositoryExceptionMapsTo500() {
        Response response = new MarkdownImportResource((md, publish) -> {
            throw new IllegalStateException("boom");
        }).importDocument("x", false);
        assertEquals(500, response.getStatus());
        ErrorResponse error = (ErrorResponse) response.getEntity();
        assertEquals("repository-error", error.code());
        assertFalse(error.message().contains("boom"), "internal details stay in the log");
    }
}
