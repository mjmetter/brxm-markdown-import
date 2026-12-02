package nl.michaelmetternich.brxm.markdownimport.mapping;

import java.util.List;
import java.util.Optional;

/** The mapped values; {@code htmlFieldPath} is the field the body went to, or null if there is none. */
public record MappedFields(List<FieldValue> values, String htmlFieldPath) {

    public Optional<String> string(String path) {
        return values.stream()
                .filter(v -> v.path().equals(path) && v instanceof FieldValue.StringValue)
                .map(v -> ((FieldValue.StringValue) v).value())
                .findFirst();
    }
}
