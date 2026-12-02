package nl.michaelmetternich.brxm.markdownimport.jcr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.onehippo.cms7.services.contenttype.ContentType;
import org.onehippo.cms7.services.contenttype.ContentTypeChild;
import org.onehippo.cms7.services.contenttype.ContentTypeProperty;

import nl.michaelmetternich.brxm.markdownimport.model.DocumentTypeSpec;
import nl.michaelmetternich.brxm.markdownimport.model.FieldKind;
import nl.michaelmetternich.brxm.markdownimport.model.FieldSpec;

class ContentTypeSpecsTest {

    private static ContentTypeProperty property(String name, String effectiveType, boolean multiple, boolean derived) {
        ContentTypeProperty p = mock(ContentTypeProperty.class);
        when(p.getName()).thenReturn(name);
        when(p.getEffectiveType()).thenReturn(effectiveType);
        when(p.isMultiple()).thenReturn(multiple);
        when(p.isDerivedItem()).thenReturn(derived);
        return p;
    }

    private static ContentTypeChild child(String name, String effectiveType) {
        ContentTypeChild c = mock(ContentTypeChild.class);
        when(c.getName()).thenReturn(name);
        when(c.getEffectiveType()).thenReturn(effectiveType);
        return c;
    }

    @Test
    void mapsNonDerivedItemsToFieldSpecs() {
        Map<String, ContentTypeProperty> properties = new LinkedHashMap<>();
        for (ContentTypeProperty p : new ContentTypeProperty[] {
                property("website:title", "String", false, false),
                property("website:tags", "String", true, false),
                property("website:publicationdate", "Date", false, false),
                property("website:featured", "Boolean", false, false),
                property("website:rank", "Long", false, false),
                property("website:score", "Double", false, false),
                property("website:link", "Docbase", false, false),
                property("hippostd:state", "String", false, true)}) {
            properties.put(p.getName(), p);
        }
        Map<String, ContentTypeChild> children = new LinkedHashMap<>();
        children.put("website:content", child("website:content", "hippostd:html"));
        children.put("website:image", child("website:image", "hippogallerypicker:imagelink"));

        ContentType type = mock(ContentType.class);
        when(type.getName()).thenReturn("website:article");
        when(type.getPrefix()).thenReturn("website");
        when(type.getProperties()).thenReturn((Map) properties);
        when(type.getChildren()).thenReturn((Map) children);

        DocumentTypeSpec spec = ContentTypeSpecs.from(type);
        assertEquals("website:article", spec.name());
        assertEquals("website", spec.prefix());
        assertEquals(java.util.List.of(
                new FieldSpec("website:title", FieldKind.STRING, false),
                new FieldSpec("website:tags", FieldKind.STRING, true),
                new FieldSpec("website:publicationdate", FieldKind.DATE, false),
                new FieldSpec("website:featured", FieldKind.BOOLEAN, false),
                new FieldSpec("website:rank", FieldKind.LONG, false),
                new FieldSpec("website:score", FieldKind.DOUBLE, false),
                new FieldSpec("website:link", FieldKind.UNSUPPORTED, false),
                new FieldSpec("website:content", FieldKind.HTML, false),
                new FieldSpec("website:image", FieldKind.UNSUPPORTED, false)), spec.fields());
    }
}
