package nl.michaelmetternich.brxm.markdownimport.mapping;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import nl.michaelmetternich.brxm.markdownimport.ImportException;
import nl.michaelmetternich.brxm.markdownimport.mapping.FieldValue.*;
import nl.michaelmetternich.brxm.markdownimport.model.DocumentTypeSpec;
import nl.michaelmetternich.brxm.markdownimport.model.FieldKind;
import nl.michaelmetternich.brxm.markdownimport.model.FieldSpec;

class FieldMapperTest {

    private static final ZoneId AMSTERDAM = ZoneId.of("Europe/Amsterdam");
    private final FieldMapper mapper = new FieldMapper(AMSTERDAM);

    private static final DocumentTypeSpec ARTICLE = new DocumentTypeSpec("website:article", "website", List.of(
            new FieldSpec("website:title", FieldKind.STRING, false),
            new FieldSpec("website:tags", FieldKind.STRING, true),
            new FieldSpec("website:publicationdate", FieldKind.DATE, false),
            new FieldSpec("website:featured", FieldKind.BOOLEAN, false),
            new FieldSpec("website:rank", FieldKind.LONG, false),
            new FieldSpec("website:score", FieldKind.DOUBLE, false),
            new FieldSpec("website:content", FieldKind.HTML, false),
            new FieldSpec("website:image", FieldKind.UNSUPPORTED, false),
            new FieldSpec("website:hero", FieldKind.IMAGE_LINK, false)));

    private static final DocumentTypeSpec TWO_HTML = new DocumentTypeSpec("x:page", "x", List.of(
            new FieldSpec("x:left", FieldKind.HTML, false), new FieldSpec("x:right", FieldKind.HTML, false)));

    private static final DocumentTypeSpec NO_HTML = new DocumentTypeSpec("x:plain", "x", List.of(
            new FieldSpec("x:title", FieldKind.STRING, false)));

    private MappedFields map(DocumentTypeSpec type, Map<String, Object> values, String html) {
        return mapper.map(type, values, html, Optional.empty());
    }

    private static Map<String, Object> of(String key, Object value) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put(key, value);
        return m;
    }

    private static void assertCode(String code, Runnable r) {
        ImportException e = assertThrows(ImportException.class, r::run);
        assertEquals(400, e.status());
        assertEquals(code, e.code());
    }

    @Test
    void mapsQualifiedKey() {
        assertEquals(new StringValue("website:title", "Hi"),
                map(ARTICLE, of("website:title", "Hi"), "").values().get(0));
    }

    @Test
    void mapsShortKeyWithTypePrefix() {
        assertEquals(new StringValue("website:title", "Hi"), map(ARTICLE, of("title", "Hi"), "").values().get(0));
    }

    @Test
    void rejectsUnknownField() {
        assertCode("unknown-field", () -> map(ARTICLE, of("foo", "bar"), ""));
    }

    @Test
    void rejectsSystemProperty() {
        assertCode("unknown-field", () -> map(ARTICLE, of("hippostd:state", "published"), ""));
    }

    @Test
    void rejectsListForSingleValuedField() {
        assertCode("invalid-value", () -> map(ARTICLE, of("title", List.of("a", "b")), ""));
    }

    @Test
    void acceptsListForMultipleField() {
        assertEquals(new StringListValue("website:tags", List.of("a", "b")),
                map(ARTICLE, of("tags", List.of("a", "b")), "").values().get(0));
        assertEquals(new StringListValue("website:tags", List.of("a")),
                map(ARTICLE, of("tags", "a"), "").values().get(0));
    }

    @Test
    void dateOnlyBecomesStartOfDayInZone() {
        DateValue v = (DateValue) map(ARTICLE, of("publicationdate", "2026-12-02"), "").values().get(0);
        assertEquals(ZonedDateTime.of(2026, 12, 2, 0, 0, 0, 0, AMSTERDAM).toInstant(),
                Instant.ofEpochMilli(v.value().getTimeInMillis()));
    }

    @Test
    void keepsOffsetDateTime() {
        DateValue v = (DateValue) map(ARTICLE, of("publicationdate", "2026-12-02T10:30:00+05:00"), "").values().get(0);
        assertEquals(Instant.parse("2026-12-02T05:30:00Z"), Instant.ofEpochMilli(v.value().getTimeInMillis()));
        assertEquals(5 * 3600 * 1000, v.value().getTimeZone().getRawOffset());
    }

    @Test
    void rejectsInvalidDate() {
        assertCode("invalid-value", () -> map(ARTICLE, of("publicationdate", "yesterday"), ""));
        assertCode("invalid-value", () -> map(ARTICLE, of("publicationdate", 5L), ""));
    }

    @Test
    void mapsBooleanAndLongFields() {
        MappedFields fields = map(ARTICLE, new LinkedHashMap<>(Map.of("featured", true, "rank", 3L)), "");
        assertTrue(fields.values().contains(new BooleanValue("website:featured", true)));
        assertTrue(fields.values().contains(new LongValue("website:rank", 3L)));
        assertCode("invalid-value", () -> map(ARTICLE, of("featured", "yes"), ""));
        assertCode("invalid-value", () -> map(ARTICLE, of("rank", "3"), ""));
        assertEquals(new DoubleValue("website:score", 2.0), map(ARTICLE, of("score", 2L), "").values().get(0));
    }

    @Test
    void rejectsHtmlFieldInFrontMatter() {
        assertCode("unsupported-field", () -> map(ARTICLE, of("content", "<p>x</p>"), ""));
    }

    @Test
    void rejectsUnsupportedCompoundField() {
        assertCode("unsupported-field", () -> map(ARTICLE, of("image", "x.png"), ""));
    }

    @Test
    void bodyGoesToSingleHtmlField() {
        MappedFields fields = map(ARTICLE, of("title", "Hi"), "<p>Body</p>");
        assertEquals("website:content", fields.htmlFieldPath());
        assertTrue(fields.values().contains(new HtmlValue("website:content", "<p>Body</p>")));
    }

    @Test
    void requiresBodyFieldWhenSeveralHtmlFields() {
        assertCode("ambiguous-body-field", () -> map(TWO_HTML, Map.of(), "<p>x</p>"));
        MappedFields fields = mapper.map(TWO_HTML, Map.of(), "<p>x</p>", Optional.of("right"));
        assertEquals("x:right", fields.htmlFieldPath());
        assertCode("invalid-value", () -> mapper.map(TWO_HTML, Map.of(), "<p>x</p>", Optional.of("title")));
    }

    @Test
    void rejectsBodyWhenNoHtmlField() {
        assertCode("no-html-field", () -> map(NO_HTML, Map.of(), "<p>x</p>"));
        assertNull(map(NO_HTML, Map.of(), "").htmlFieldPath());
    }

    @Test
    void imageFieldBecomesAReferenceToASentFile() {
        MappedFields fields = mapper.map(ARTICLE, java.util.Map.of("hero", " images/hero.png "), "",
                java.util.Optional.empty());
        assertTrue(fields.values().contains(new FieldValue.ImageFileValue("website:hero", "images/hero.png")));
        for (Object bad : new Object[] {"", 3L, java.util.List.of("a.png")}) {
            ImportException e = assertThrows(ImportException.class, () -> mapper.map(ARTICLE,
                    java.util.Map.of("hero", bad), "", java.util.Optional.empty()));
            assertEquals("invalid-value", e.code());
            assertEquals("hero", e.field());
        }
    }
}
