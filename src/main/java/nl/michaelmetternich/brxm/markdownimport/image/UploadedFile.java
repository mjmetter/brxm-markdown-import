package nl.michaelmetternich.brxm.markdownimport.image;

/** A file sent with the request; {@code name} is the reference the front matter uses for it. */
public record UploadedFile(String name, byte[] content) {
}
