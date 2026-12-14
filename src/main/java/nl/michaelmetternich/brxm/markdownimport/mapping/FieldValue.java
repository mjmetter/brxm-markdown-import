package nl.michaelmetternich.brxm.markdownimport.mapping;

import java.util.Calendar;
import java.util.List;

/** A value ready to be written to the field {@link #path()} of a document. */
public sealed interface FieldValue {

    String path();

    record StringValue(String path, String value) implements FieldValue {
    }

    record StringListValue(String path, List<String> values) implements FieldValue {
    }

    record DateValue(String path, Calendar value) implements FieldValue {
    }

    record BooleanValue(String path, boolean value) implements FieldValue {
    }

    record LongValue(String path, long value) implements FieldValue {
    }

    record DoubleValue(String path, double value) implements FieldValue {
    }

    record HtmlValue(String path, String html) implements FieldValue {
    }

    /** An image field as the front matter gives it: a reference to a file sent with the request. */
    record ImageFileValue(String path, String file) implements FieldValue {
    }

    /** An image field ready to write: the id (handle UUID) of the image in the gallery. */
    record ImageLinkValue(String path, String imageId) implements FieldValue {
    }
}
