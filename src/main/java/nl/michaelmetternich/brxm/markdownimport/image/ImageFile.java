package nl.michaelmetternich.brxm.markdownimport.image;

/** An uploaded image that passed {@link ImageInspector}: ready to store. */
public record ImageFile(String fileName, byte[] content, String mimeType, int width, int height, String sha256) {
}
