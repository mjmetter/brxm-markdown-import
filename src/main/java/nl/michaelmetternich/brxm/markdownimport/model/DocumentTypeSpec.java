package nl.michaelmetternich.brxm.markdownimport.model;

import java.util.List;
import java.util.Optional;

public record DocumentTypeSpec(String name, String prefix, List<FieldSpec> fields) {

    /** Finds a field by its exact name ({@code website:title}) or by short name ({@code title}). */
    public Optional<FieldSpec> find(String key) {
        String path = key.contains(":") ? key : prefix + ":" + key;
        return fields.stream().filter(f -> f.path().equals(path)).findFirst();
    }

    public List<FieldSpec> htmlFields() {
        return fields.stream().filter(f -> f.kind() == FieldKind.HTML).toList();
    }
}
