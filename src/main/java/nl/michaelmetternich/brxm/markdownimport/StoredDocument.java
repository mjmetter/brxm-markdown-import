package nl.michaelmetternich.brxm.markdownimport;

/** A document as the store knows it: the handle id and path, its type, node name and display name. */
public record StoredDocument(String id, String path, String type, String name, String displayName) {
}
