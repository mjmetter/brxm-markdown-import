package nl.michaelmetternich.brxm.markdownimport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class NodeNamesTest {

    @Test
    void slugifiesTitle() {
        assertEquals("hello-world-2026", NodeNames.slugify("  Hello, World! (2026) "));
    }

    @Test
    void stripsDiacritics() {
        assertEquals("cafe-creme-uber", NodeNames.slugify("Café Crème Über"));
    }

    @Test
    void rejectsIllegalExplicitName() {
        for (String bad : new String[] {"a/b", "a:b", "a[b", "a]b", "a*b", "a|b", " a", "..", "a\nb"}) {
            ImportException e = assertThrows(ImportException.class, () -> NodeNames.validate(bad), bad);
            assertEquals("invalid-name", e.code());
        }
        assertEquals("good-name_1.x", NodeNames.validate("good-name_1.x"));
    }

    @Test
    void rejectsBlankSlug() {
        ImportException e = assertThrows(ImportException.class, () -> NodeNames.validate(NodeNames.slugify("???")));
        assertEquals(400, e.status());
        assertEquals("invalid-name", e.code());
    }
}
