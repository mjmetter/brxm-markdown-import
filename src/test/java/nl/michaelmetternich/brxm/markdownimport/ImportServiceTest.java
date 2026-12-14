package nl.michaelmetternich.brxm.markdownimport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import nl.michaelmetternich.brxm.markdownimport.image.GalleryImage;
import nl.michaelmetternich.brxm.markdownimport.image.TestImages;
import nl.michaelmetternich.brxm.markdownimport.image.UploadedFile;
import nl.michaelmetternich.brxm.markdownimport.mapping.FieldMapper;
import nl.michaelmetternich.brxm.markdownimport.mapping.FieldValue;

class ImportServiceTest {

    private static final String FOLDER = "/content/documents/website/articles";
    private static final String NEW_DOC = "---\ntype: website:article\nfolder: website/articles\n"
            + "title: Hello World\nintroduction: Intro\n---\n# Heading\n";

    private FakeDocumentStore store;
    private ImportService service;

    @BeforeEach
    void setUp() {
        store = new FakeDocumentStore();
        service = new ImportService(store, "/content/documents", "/content/gallery", new FieldMapper(ZoneId.of("Europe/Amsterdam")));
    }

    private ImportException failure(String markdown, boolean publish) {
        return assertThrows(ImportException.class, () -> service.importMarkdown(markdown, publish));
    }

    private void assertFailure(int status, String code, String markdown) {
        ImportException e = failure(markdown, false);
        assertEquals(status, e.status());
        assertEquals(code, e.code());
        assertTrue(store.calls.isEmpty(), "nothing may be written");
    }

    @Test
    void createsWhenNoId() {
        ImportResult result = service.importMarkdown(NEW_DOC, false);
        assertTrue(result.created());
        assertEquals(List.of("create"), store.calls);
        assertEquals("website:article", result.type());
        assertEquals(FOLDER + "/hello-world", result.path());
        assertTrue(store.written.get(0).values().contains(
                new FieldValue.HtmlValue("website:content", "<h1>Heading</h1>")));
    }

    @Test
    void createDerivesDisplayNameFromTitleAndNameFromSlug() {
        ImportResult result = service.importMarkdown(NEW_DOC, false);
        assertEquals("Hello World", result.displayName());
        assertEquals("hello-world", result.name());
        ImportResult explicit = service.importMarkdown(NEW_DOC.replace("title:",
                "name: custom\ndisplayName: Shown\ntitle:"), false);
        assertEquals("custom", explicit.name());
        assertEquals("Shown", explicit.displayName());
    }

    @Test
    void createWithExistingNameIsConflict() {
        store.add(FOLDER, "hello-world", "Hello World");
        assertFailure(409, "name-exists", NEW_DOC);
    }

    @Test
    void createWithoutTypeIsBadRequest() {
        assertFailure(400, "missing-type", NEW_DOC.replace("type: website:article\n", ""));
    }

    @Test
    void createWithUnknownTypeIsBadRequest() {
        assertFailure(400, "unknown-type", NEW_DOC.replace("website:article", "website:nope"));
    }

    @Test
    void createWithoutFolderIsBadRequest() {
        assertFailure(400, "missing-folder", NEW_DOC.replace("folder: website/articles\n", ""));
    }

    @Test
    void createOutsideContentRootIsBadRequest() {
        assertFailure(400, "invalid-folder", NEW_DOC.replace("website/articles", "/content/gallery"));
        assertFailure(400, "invalid-folder", NEW_DOC.replace("website/articles", "/content/documentsX/a"));
        assertFailure(400, "invalid-folder", NEW_DOC.replace("website/articles", "../gallery"));
    }

    @Test
    void createInMissingFolderIsBadRequest() {
        assertFailure(400, "folder-not-found", NEW_DOC.replace("website/articles", "website/missing"));
    }

    @Test
    void createAcceptsAbsoluteFolderInsideRoot() {
        ImportResult result = service.importMarkdown(NEW_DOC.replace("website/articles", FOLDER), false);
        assertEquals(FOLDER + "/hello-world", result.path());
    }

    @Test
    void createWithoutTitleOrDisplayNameIsBadRequest() {
        assertFailure(400, "missing-display-name", NEW_DOC.replace("title: Hello World\n", ""));
    }

    @Test
    void validationFailsBeforeAnythingIsCreated() {
        assertFailure(400, "unknown-field", NEW_DOC.replace("introduction", "bogus"));
        assertFailure(400, "invalid-front-matter", "no front matter");
        assertFailure(400, "invalid-name", NEW_DOC.replace("title:", "name: a/b\ntitle:"));
        assertFalse(store.documents.values().iterator().hasNext());
    }

    @Test
    void updatesWhenIdGiven() {
        StoredDocument existing = store.add(FOLDER, "hello", "Hello");
        ImportResult result = service.importMarkdown(
                "---\nid: " + existing.id() + "\ntitle: New title\n---\nBody", false);
        assertFalse(result.created());
        assertEquals(existing.id(), result.id());
        assertEquals(List.of("update"), store.calls);
        assertTrue(result.warnings().isEmpty());
    }

    @Test
    void updateWithUnknownIdIsNotFound() {
        assertFailure(404, "document-not-found", "---\nid: " + UUID.randomUUID() + "\ntitle: x\n---\n");
    }

    @Test
    void updateOutsideContentRootIsNotFound() {
        StoredDocument outside = store.add("/content/gallery/images", "pic", "Pic");
        assertFailure(404, "document-not-found", "---\nid: " + outside.id() + "\ntitle: x\n---\n");
    }

    @Test
    void updateWithMismatchedTypeIsBadRequest() {
        StoredDocument existing = store.add(FOLDER, "hello", "Hello");
        assertFailure(400, "type-mismatch",
                "---\nid: " + existing.id() + "\ntype: website:other\n---\n");
    }

    @Test
    void updateIgnoresFolderAndNameWithWarning() {
        StoredDocument existing = store.add(FOLDER, "hello", "Hello");
        ImportResult result = service.importMarkdown("---\nid: " + existing.id()
                + "\nfolder: elsewhere\nname: other\ntype: website:article\n---\nBody", false);
        assertEquals(2, result.warnings().size());
        assertEquals(existing.path(), result.path());
    }

    @Test
    void updateWithUnchangedFolderAndNameHasNoWarnings() {
        StoredDocument existing = store.add(FOLDER, "hello", "Hello");
        ImportResult result = service.importMarkdown("---\nid: " + existing.id()
                + "\nfolder: " + FOLDER + "\nname: hello\ntype: website:article\n---\nBody", false);
        assertTrue(result.warnings().isEmpty());
    }

    @Test
    void doesNotPublishByDefault() {
        ImportResult result = service.importMarkdown(NEW_DOC, false);
        assertFalse(result.published());
        assertFalse(store.lastPublish);
    }

    @Test
    void publishesWhenRequested() {
        ImportResult result = service.importMarkdown(NEW_DOC, true);
        assertTrue(result.published());
        assertTrue(store.lastPublish);
    }

    @Test
    void publishWithoutEditorPermissionIsForbidden() {
        store.canPublish = false;
        ImportException e = failure(NEW_DOC, true);
        assertEquals(403, e.status());
        assertEquals("publish-not-allowed", e.code());
        assertTrue(store.calls.isEmpty());
        assertFalse(service.importMarkdown(NEW_DOC, false).published());
    }

    @Test
    void documentInUseIsConflict() {
        StoredDocument existing = store.add(FOLDER, "hello", "Hello");
        store.inUseBy = "editor1";
        ImportException e = failure("---\nid: " + existing.id() + "\ntitle: x\n---\n", false);
        assertEquals(409, e.status());
        assertEquals("document-in-use", e.code());
        assertTrue(e.getMessage().contains("editor1"));
    }

    // --- hero images ---

    private static final String GALLERY = "/content/gallery/website";
    private static final String WITH_IMAGE = NEW_DOC.replace("introduction: Intro\n",
            "introduction: Intro\nimage: images/hero.png\nimageFolder: website\n");
    private static final byte[] HERO = TestImages.png(Color.ORANGE);

    private static Map<String, UploadedFile> hero(byte[] content) {
        return Map.of("images/hero.png", new UploadedFile("images/hero.png", content));
    }

    private ImportException imageFailure(String markdown, Map<String, UploadedFile> files) {
        ImportException e = assertThrows(ImportException.class, () -> service.importMarkdown(markdown, files, false));
        assertTrue(store.calls.isEmpty(), "nothing may be written, but: " + store.calls);
        return e;
    }

    private static String updateOf(StoredDocument doc) {
        return WITH_IMAGE.replace("---\ntype:", "---\nid: " + doc.id() + "\ntype:");
    }

    @Test
    void createsTheImageFirstThenLinksItFromTheDocument() {
        ImportResult result = service.importMarkdown(WITH_IMAGE, hero(HERO), false);
        assertEquals(List.of("createImage " + GALLERY + "/hero.png", "create"), store.calls);
        String imageId = store.images.get(GALLERY + "/hero.png").id();
        assertTrue(store.written.get(0).values().contains(new FieldValue.ImageLinkValue("website:image", imageId)));
        assertEquals(List.of(new ImportResult.ImportedImage("website:image", imageId, GALLERY + "/hero.png",
                "created")), result.images());
    }

    @Test
    void reusesAnIdenticalImageWithoutWritingIt() {
        GalleryImage existing = store.addImage(GALLERY, "hero.png", HERO);
        ImportResult result = service.importMarkdown(WITH_IMAGE, hero(HERO), false);
        assertEquals(List.of("create"), store.calls);
        assertEquals("unchanged", result.images().get(0).action());
        assertEquals(existing.id(), result.images().get(0).id());
    }

    @Test
    void neverOverwritesADifferentImageAnotherDocumentMayUse() {
        store.addImage(GALLERY, "hero.png", TestImages.png(Color.BLUE));
        assertEquals("image-exists", imageFailure(WITH_IMAGE, hero(HERO)).code());
        // Updating a document that links to some other image doesn't make it ours either.
        StoredDocument doc = store.add(FOLDER, "hello-world", "Hello World");
        store.links.put(doc.id() + "|website:image", "some-other-image");
        assertEquals(409, imageFailure(updateOf(doc), hero(HERO)).status());
    }

    @Test
    void replacesTheImageThisDocumentAlreadyShowsWhenItChanged() {
        GalleryImage existing = store.addImage(GALLERY, "hero.png", TestImages.png(Color.BLUE));
        StoredDocument doc = store.add(FOLDER, "hello-world", "Hello World");
        store.links.put(doc.id() + "|website:image", existing.id());
        ImportResult result = service.importMarkdown(updateOf(doc), hero(HERO), false);
        assertEquals(List.of("replaceImage " + GALLERY + "/hero.png", "update"), store.calls);
        assertEquals("replaced", result.images().get(0).action());
        assertEquals(existing.id(), result.images().get(0).id());
    }

    @Test
    void neverReplacesAnImageOtherDocumentsShowToo() {
        GalleryImage existing = store.addImage(GALLERY, "hero.png", TestImages.png(Color.BLUE));
        StoredDocument doc = store.add(FOLDER, "hello-world", "Hello World");
        store.links.put(doc.id() + "|website:image", existing.id());
        store.sharedImages.add(existing.id());
        ImportException e = imageFailure(updateOf(doc), hero(HERO));
        assertEquals(409, e.status());
        assertEquals("image-shared", e.code());
        // the same content is still fine: nothing changes for anyone
        assertEquals("unchanged", service.importMarkdown(updateOf(doc), hero(TestImages.png(Color.BLUE)), false)
                .images().get(0).action());
    }

    @Test
    void imageProblemsAreFoundBeforeAnythingIsWritten() {
        assertEquals("missing-image-folder", imageFailure(WITH_IMAGE.replace("imageFolder: website\n", ""),
                hero(HERO)).code());
        assertEquals("image-folder-not-found", imageFailure(WITH_IMAGE.replace("imageFolder: website",
                "imageFolder: elsewhere"), hero(HERO)).code());
        assertEquals("invalid-folder", imageFailure(WITH_IMAGE.replace("imageFolder: website",
                "imageFolder: ../documents"), hero(HERO)).code());
        assertEquals("image-not-sent", imageFailure(WITH_IMAGE, Map.of()).code());
        assertEquals("invalid-image", imageFailure(WITH_IMAGE, hero("nope".getBytes())).code());
        // A document problem found after the images were planned still writes nothing.
        store.add(FOLDER, "hello-world", "Hello World");
        assertEquals("name-exists", imageFailure(WITH_IMAGE, hero(HERO)).code());
    }

    @Test
    void imageFieldNeedsAPath() {
        assertFailure(400, "invalid-value", NEW_DOC.replace("introduction: Intro\n",
                "introduction: Intro\nimage: 3\nimageFolder: website\n"));
    }

    @Test
    void warnsAboutAnUnusedFileOrImageFolder() {
        ImportResult result = service.importMarkdown(NEW_DOC.replace("introduction: Intro\n",
                "introduction: Intro\nimageFolder: website\n"), hero(HERO), false);
        assertEquals(List.of("'images/hero.png' was sent but no field refers to it",
                "'imageFolder' is ignored: no image field is set"), result.warnings());
        assertEquals(List.of("create"), store.calls);
        assertTrue(result.images().isEmpty());
    }
}
