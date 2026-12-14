package nl.michaelmetternich.brxm.markdownimport.image;

/** An image already in the gallery: its handle id, path and the SHA-256 of its original. */
public record GalleryImage(String id, String path, String sha256) {
}
