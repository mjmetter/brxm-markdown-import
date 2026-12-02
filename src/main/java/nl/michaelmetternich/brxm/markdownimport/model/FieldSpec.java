package nl.michaelmetternich.brxm.markdownimport.model;

/** One field of a document type: JCR property or child node name (with prefix), kind and cardinality. */
public record FieldSpec(String path, FieldKind kind, boolean multiple) {
}
