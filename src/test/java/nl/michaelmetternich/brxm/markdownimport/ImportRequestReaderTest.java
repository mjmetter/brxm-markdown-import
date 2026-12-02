package nl.michaelmetternich.brxm.markdownimport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class ImportRequestReaderTest {

    private static final String ID = "3F2504E0-4F89-11D3-9A0C-0305E82C3301";

    @Test
    void extractsReservedKeys() {
        Map<String, Object> fm = new LinkedHashMap<>();
        fm.put("id", ID);
        fm.put("type", "website:article");
        fm.put("folder", "website/articles");
        fm.put("name", "hello");
        fm.put("displayName", "Hello");
        fm.put("bodyField", "content");
        ImportRequest request = ImportRequestReader.read(fm);
        assertEquals(ID.toLowerCase(), request.id());
        assertEquals("website:article", request.type());
        assertEquals("website/articles", request.folder());
        assertEquals("hello", request.name());
        assertEquals("Hello", request.displayName());
        assertEquals("content", request.bodyField());
    }

    @Test
    void reservedKeysAreNotFieldValues() {
        Map<String, Object> fm = new LinkedHashMap<>();
        fm.put("type", "website:article");
        fm.put("title", "Hello");
        fm.put("tags", List.of("a"));
        ImportRequest request = ImportRequestReader.read(fm);
        assertEquals(Map.of("title", "Hello", "tags", List.of("a")), request.fieldValues());
        assertNull(request.id());
        assertNull(request.folder());
    }

    @Test
    void rejectsIdThatIsNotUuid() {
        ImportException e = assertThrows(ImportException.class,
                () -> ImportRequestReader.read(Map.of("id", "not-a-uuid")));
        assertEquals(400, e.status());
        assertEquals("id", e.field());
    }

    @Test
    void rejectsReservedKeyWithListValue() {
        assertThrows(ImportException.class, () -> ImportRequestReader.read(Map.of("folder", List.of("a"))));
    }
}
