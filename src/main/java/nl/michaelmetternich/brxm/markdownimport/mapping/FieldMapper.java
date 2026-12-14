package nl.michaelmetternich.brxm.markdownimport.mapping;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import nl.michaelmetternich.brxm.markdownimport.ImportException;
import nl.michaelmetternich.brxm.markdownimport.mapping.FieldValue.*;
import nl.michaelmetternich.brxm.markdownimport.model.DocumentTypeSpec;
import nl.michaelmetternich.brxm.markdownimport.model.FieldKind;
import nl.michaelmetternich.brxm.markdownimport.model.FieldSpec;

/** Maps front matter values and the rendered body onto the fields of a document type. */
public final class FieldMapper {

    private final ZoneId zone;

    public FieldMapper(ZoneId zone) {
        this.zone = zone;
    }

    public MappedFields map(DocumentTypeSpec type, Map<String, Object> fieldValues, String html,
                            Optional<String> bodyField) {
        List<FieldValue> values = new ArrayList<>();
        for (Map.Entry<String, Object> entry : fieldValues.entrySet()) {
            FieldSpec spec = type.find(entry.getKey()).orElseThrow(() -> ImportException.badRequest(
                    "unknown-field", "'" + entry.getKey() + "' is not a field of " + type.name(), entry.getKey()));
            values.add(convert(spec, entry.getKey(), entry.getValue()));
        }
        Optional<FieldSpec> htmlField = bodyField(type, html, bodyField);
        htmlField.ifPresent(f -> values.add(new HtmlValue(f.path(), html)));
        return new MappedFields(values, htmlField.map(FieldSpec::path).orElse(null));
    }

    private Optional<FieldSpec> bodyField(DocumentTypeSpec type, String html, Optional<String> bodyField) {
        List<FieldSpec> htmlFields = type.htmlFields();
        if (bodyField.isPresent()) {
            return Optional.of(type.find(bodyField.get())
                    .filter(f -> f.kind() == FieldKind.HTML)
                    .orElseThrow(() -> ImportException.badRequest("invalid-value",
                            "'" + bodyField.get() + "' is not a rich text field of " + type.name(), "bodyField")));
        }
        if (htmlFields.size() == 1) {
            return Optional.of(htmlFields.get(0));
        }
        if (html.isBlank()) {
            return Optional.empty();
        }
        if (htmlFields.isEmpty()) {
            throw ImportException.badRequest("no-html-field",
                    type.name() + " has no rich text field to put the Markdown body in");
        }
        throw ImportException.badRequest("ambiguous-body-field",
                type.name() + " has several rich text fields; set 'bodyField' in the front matter");
    }

    private FieldValue convert(FieldSpec spec, String key, Object value) {
        String path = spec.path();
        if (spec.kind() == FieldKind.HTML || spec.kind() == FieldKind.UNSUPPORTED
                || (spec.multiple() && spec.kind() != FieldKind.STRING)) {
            throw ImportException.badRequest("unsupported-field",
                    "'" + key + "' cannot be set from front matter", key);
        }
        if (value instanceof List<?> list) {
            if (!spec.multiple()) {
                throw invalid(key, "expects a single value, not a list");
            }
            return new StringListValue(path, list.stream().map(v -> text(key, v)).toList());
        }
        return switch (spec.kind()) {
            case IMAGE_LINK -> {
                if (value instanceof String s && !s.isBlank()) {
                    yield new ImageFileValue(path, s.trim());
                }
                throw invalid(key, "expects the path of an image file sent with the request");
            }
            case STRING -> spec.multiple() ? new StringListValue(path, List.of(text(key, value)))
                    : new StringValue(path, text(key, value));
            case DATE -> new DateValue(path, date(key, value));
            case BOOLEAN -> {
                if (value instanceof Boolean b) {
                    yield new BooleanValue(path, b);
                }
                throw invalid(key, "expects true or false");
            }
            case LONG -> {
                if (value instanceof Long l) {
                    yield new LongValue(path, l);
                }
                throw invalid(key, "expects a whole number");
            }
            case DOUBLE -> {
                if (value instanceof Number n) {
                    yield new DoubleValue(path, n.doubleValue());
                }
                throw invalid(key, "expects a number");
            }
            default -> throw new IllegalStateException("unreachable: " + spec.kind());
        };
    }

    private static String text(String key, Object value) {
        if (value instanceof String || value instanceof Number || value instanceof Boolean) {
            return value.toString();
        }
        throw invalid(key, "expects text");
    }

    private Calendar date(String key, Object value) {
        if (value instanceof String s) {
            String text = s.trim();
            try {
                return GregorianCalendar.from(LocalDate.parse(text).atStartOfDay(zone));
            } catch (DateTimeParseException ignored) {
                // not a plain date
            }
            try {
                return GregorianCalendar.from(ZonedDateTime.parse(text));
            } catch (DateTimeParseException ignored) {
                // no offset
            }
            try {
                return GregorianCalendar.from(LocalDateTime.parse(text).atZone(zone));
            } catch (DateTimeParseException ignored) {
                // fall through
            }
        }
        throw invalid(key, "expects a date such as 2026-12-02 or 2026-12-02T10:30:00+01:00");
    }

    private static ImportException invalid(String key, String message) {
        return ImportException.badRequest("invalid-value", "'" + key + "' " + message, key);
    }
}
