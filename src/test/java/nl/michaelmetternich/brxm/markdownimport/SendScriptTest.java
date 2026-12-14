package nl.michaelmetternich.brxm.markdownimport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Runs bin/md-import against a stub HTTP server. */
class SendScriptTest {

    private static final String ID = "3f2504e0-4f89-11d3-9a0c-0305e82c3301";
    private static final Path SCRIPT = Path.of("bin", "md-import").toAbsolutePath();

    record Received(String method, String uriWithQuery, String authorization, String contentType, String body,
                    String requestedBy) {
    }

    private HttpServer server;
    private final AtomicReference<Received> received = new AtomicReference<>();
    private volatile int status = 201;
    private volatile String responseBody = "{\"id\":\"" + ID + "\",\"created\":true,\"warnings\":[]}";

    @TempDir
    Path dir;

    @BeforeEach
    void startServer() throws IOException {
        Assumptions.assumeTrue(toolExists("bash") && toolExists("curl"), "bash and curl are needed");
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            byte[] body = exchange.getRequestBody().readAllBytes();
            received.set(new Received(exchange.getRequestMethod(), exchange.getRequestURI().toString(),
                    exchange.getRequestHeaders().getFirst("Authorization"),
                    exchange.getRequestHeaders().getFirst("Content-Type"),
                    new String(body, StandardCharsets.ISO_8859_1),
                    exchange.getRequestHeaders().getFirst("X-Requested-By")));
            byte[] response = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    private static boolean toolExists(String tool) {
        try {
            return new ProcessBuilder(tool, "--version").redirectErrorStream(true).start().waitFor() == 0;
        } catch (IOException | InterruptedException e) {
            return false;
        }
    }

    record Run(int exit, String stdout, String stderr) {
    }

    private Run run(Map<String, String> env, String... args) throws Exception {
        List<String> command = new java.util.ArrayList<>(List.of("bash", SCRIPT.toString()));
        command.addAll(List.of(args));
        ProcessBuilder pb = new ProcessBuilder(command);
        pb.environment().keySet().removeIf(k -> k.startsWith("MD_IMPORT_"));
        pb.environment().put("NO_PROXY", "*");
        pb.environment().put("no_proxy", "*");
        pb.environment().putAll(env);
        Path out = Files.createTempFile(dir, "out", ".txt");
        Path err = Files.createTempFile(dir, "err", ".txt");
        Process p = pb.redirectOutput(out.toFile()).redirectError(err.toFile()).start();
        assertTrue(p.waitFor(30, TimeUnit.SECONDS), "script timed out");
        return new Run(p.exitValue(), Files.readString(out), Files.readString(err));
    }

    private Map<String, String> env() {
        return Map.of("MD_IMPORT_USER", "editor", "MD_IMPORT_PASSWORD", "secret",
                "MD_IMPORT_URL", "http://127.0.0.1:" + server.getAddress().getPort()
                        + "/cms/ws/markdown-import/documents");
    }

    private Path file(String content) throws IOException {
        Path file = dir.resolve("article.md");
        Files.writeString(file, content);
        return file;
    }

    @Test
    void writesIdIntoFrontMatterOnCreate() throws Exception {
        Path file = file("---\ntitle: Hello\n---\nBody ünïcode\n");
        Run run = run(env(), file.toString());
        assertEquals(0, run.exit(), run.stderr());
        assertEquals("---\nid: " + ID + "\ntitle: Hello\n---\nBody ünïcode\n", Files.readString(file));
        Received r = received.get();
        assertEquals("POST", r.method());
        assertEquals("/cms/ws/markdown-import/documents", r.uriWithQuery());
        assertEquals("---\ntitle: Hello\n---\nBody ünïcode\n",
                new String(r.body().getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8));
        assertTrue(r.contentType().startsWith("text/markdown"));
        assertTrue(run.stdout().contains(ID));
    }

    @Test
    void leavesFileUnchangedOnUpdate() throws Exception {
        String content = "---\nid: " + ID + "\ntitle: Hello\n---\nBody\n";
        Path file = file(content);
        status = 200;
        responseBody = "{\"id\":\"" + ID + "\",\"created\":false,\"warnings\":[]}";
        assertEquals(0, run(env(), file.toString()).exit());
        assertEquals(content, Files.readString(file));
    }

    @Test
    void doesNotAddSecondIdWhenFileAlreadyHasOne() throws Exception {
        String content = "---\ntitle: Hello\nid: " + ID + "\n---\nid: not front matter\n";
        Path file = file(content);
        assertEquals(0, run(env(), file.toString()).exit());
        assertEquals(content, Files.readString(file));
    }

    @Test
    void onlyAnIdInsideTheFrontMatterCounts() throws Exception {
        Path file = file("---\ntitle: Hello\n---\nid: in the body\n");
        assertEquals(0, run(env(), file.toString()).exit());
        assertTrue(Files.readString(file).startsWith("---\nid: " + ID + "\n"));
    }

    @Test
    void sendsPublishQueryParameter() throws Exception {
        Path file = file("---\ntitle: Hello\n---\nBody\n");
        status = 200;
        assertEquals(0, run(env(), "--publish", file.toString()).exit());
        assertEquals("/cms/ws/markdown-import/documents?publish=true", received.get().uriWithQuery());
        assertEquals(0, run(env(), file.toString()).exit());
        assertEquals("/cms/ws/markdown-import/documents", received.get().uriWithQuery());
    }

    @Test
    void sendsBasicAuthFromEnvironment() throws Exception {
        Path file = file("---\ntitle: Hello\n---\nBody\n");
        status = 200;
        String password = "p\"a\\ss:wörd $x";
        Map<String, String> env = new java.util.HashMap<>(env());
        env.put("MD_IMPORT_PASSWORD", password);
        assertEquals(0, run(env, file.toString()).exit());
        String expected = "Basic " + Base64.getEncoder()
                .encodeToString(("editor:" + password).getBytes(StandardCharsets.UTF_8));
        assertEquals(expected, received.get().authorization());
    }

    @Test
    void failsWithoutCredentials() throws Exception {
        Path file = file("---\ntitle: Hello\n---\nBody\n");
        Run run = run(Map.of("MD_IMPORT_URL", env().get("MD_IMPORT_URL")), file.toString());
        assertEquals(2, run.exit());
        assertTrue(run.stderr().contains("MD_IMPORT_USER"));
        assertNull(received.get());
    }

    @Test
    void printsErrorAndExitsNonZeroOnConflict() throws Exception {
        String content = "---\ntitle: Hello\n---\nBody\n";
        Path file = file(content);
        status = 409;
        responseBody = "{\"status\":409,\"code\":\"name-exists\",\"message\":\"exists\",\"field\":\"name\"}";
        Run run = run(env(), file.toString());
        assertEquals(1, run.exit());
        assertTrue(run.stderr().contains("name-exists"));
        assertFalse(run.stdout().contains("name-exists"));
        assertEquals(content, Files.readString(file));
    }

    // --- images ---

    @Test
    void sendsTheImageTheFrontMatterRefersToInOneMultipartRequest() throws Exception {
        Files.createDirectories(dir.resolve("images"));
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 1, 2, 3};
        Files.write(dir.resolve("images/hero.png"), png);
        Path file = file("---\ntitle: Hello\nimage: images/hero.png\nimageFolder: website\n---\nBody\n");
        // as the endpoint answers: the image has an id of its own, after the document's
        responseBody = "{\"id\":\"" + ID + "\",\"created\":true,\"warnings\":[],\"images\":[{\"field\":"
                + "\"website:image\",\"id\":\"0f0f0f0f-0000-0000-0000-000000000000\",\"action\":\"created\"}]}";
        Run run = run(env(), file.toString());
        assertEquals(0, run.exit(), run.stderr());
        Received r = received.get();
        assertTrue(r.contentType().startsWith("multipart/form-data"), r.contentType());
        assertEquals("md-import", r.requestedBy());
        assertTrue(r.body().contains("name=\"markdown\"; filename=\"article.md\""), r.body());
        assertTrue(r.body().contains("Content-Type: text/markdown"), r.body());
        assertTrue(r.body().contains("title: Hello\nimage: images/hero.png"), r.body());
        assertTrue(r.body().contains("name=\"file\"; filename=\"images/hero.png\""), r.body());
        assertTrue(r.body().contains(new String(png, StandardCharsets.ISO_8859_1)), "image bytes are sent");
        assertTrue(run.stderr().contains("sending 1 image(s): images/hero.png"), run.stderr());
        assertTrue(Files.readString(file).startsWith("---\nid: " + ID + "\n"), "the document's id is written back");
    }

    @Test
    void sendsPlainMarkdownWhenNoReferencedImageExists() throws Exception {
        // a path that isn't there, one outside the folder, one that is not an image, and a body line
        Files.writeString(dir.resolve("notes.txt"), "x");
        Path file = file("---\ntitle: Hello\nimage: images/missing.png\nother: ../up.png\nnote: notes.txt\n"
                + "---\nimage: article.md\n");
        Files.writeString(dir.resolve("up.png"), "x");
        Run run = run(env(), file.toString());
        assertEquals(0, run.exit(), run.stderr());
        assertTrue(received.get().contentType().startsWith("text/markdown"), received.get().contentType());
        assertEquals(null, received.get().requestedBy());
    }

    @Test
    void findsQuotedImagePaths() throws Exception {
        Files.write(dir.resolve("hero.jpg"), new byte[] {1});
        Path file = file("---\ntitle: Hello\nimage: \"hero.jpg\"\n---\nBody\n");
        Run run = run(env(), file.toString());
        assertEquals(0, run.exit(), run.stderr());
        assertTrue(received.get().body().contains("filename=\"hero.jpg\""), received.get().body());
    }
}
