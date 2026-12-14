package nl.michaelmetternich.brxm.markdownimport.jcr;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.onehippo.cms7.services.contenttype.ContentType;
import org.onehippo.cms7.services.contenttype.ContentTypeItem;

import nl.michaelmetternich.brxm.markdownimport.model.DocumentTypeSpec;
import nl.michaelmetternich.brxm.markdownimport.model.FieldKind;
import nl.michaelmetternich.brxm.markdownimport.model.FieldSpec;

/** Turns a brXM content type into the plain model the mapper works on. */
final class ContentTypeSpecs {

    private static final String HTML_TYPE = "hippostd:html";
    private static final String IMAGE_LINK_TYPE = "hippogallerypicker:imagelink";

    private ContentTypeSpecs() {
    }

    static DocumentTypeSpec from(ContentType type) {
        List<FieldSpec> fields = new ArrayList<>();
        for (ContentTypeItem item : type.getProperties().values()) {
            if (isField(item)) {
                fields.add(new FieldSpec(item.getName(), propertyKind(item), item.isMultiple()));
            }
        }
        for (ContentTypeItem item : type.getChildren().values()) {
            if (isField(item)) {
                fields.add(new FieldSpec(item.getName(), childKind(item), item.isMultiple()));
            }
        }
        return new DocumentTypeSpec(type.getName(), type.getPrefix(), List.copyOf(fields));
    }

    private static boolean isField(ContentTypeItem item) {
        return !item.isDerivedItem() && !item.isProtected() && !item.getName().startsWith("jcr:");
    }

    private static FieldKind propertyKind(ContentTypeItem item) {
        String effective = item.getEffectiveType() == null ? "" : item.getEffectiveType().toLowerCase(Locale.ROOT);
        return switch (effective) {
            case "string" -> FieldKind.STRING;
            case "date" -> FieldKind.DATE;
            case "boolean" -> FieldKind.BOOLEAN;
            case "long" -> FieldKind.LONG;
            case "double" -> FieldKind.DOUBLE;
            default -> FieldKind.UNSUPPORTED;
        };
    }

    private static FieldKind childKind(ContentTypeItem item) {
        if (item.isMultiple()) {
            return FieldKind.UNSUPPORTED;
        }
        if (is(item, HTML_TYPE)) {
            return FieldKind.HTML;
        }
        return is(item, IMAGE_LINK_TYPE) ? FieldKind.IMAGE_LINK : FieldKind.UNSUPPORTED;
    }

    private static boolean is(ContentTypeItem item, String type) {
        return type.equals(item.getEffectiveType()) || type.equals(item.getItemType());
    }
}
