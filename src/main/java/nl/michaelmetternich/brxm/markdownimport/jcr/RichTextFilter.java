package nl.michaelmetternich.brxm.markdownimport.jcr;

import java.io.IOException;
import java.util.List;

import org.onehippo.cms7.services.htmlprocessor.HtmlProcessorFactory;

/**
 * Passes HTML through the CMS's rich text processor, so it is stored as the CMS editor would store it.
 * Without a configured processor the CMS falls back to a no-op one; that is the CMS's own behaviour.
 */
final class RichTextFilter {

    private RichTextFilter() {
    }

    static String filter(String html) {
        try {
            return HtmlProcessorFactory.of(HtmlProcessorFactory.RICHTEXT_PROCESSOR_SERVICE)
                    .getProcessor().write(html, List.of());
        } catch (IOException | RuntimeException e) {
            // Fail closed: never store HTML that the CMS filter has not seen.
            throw new IllegalStateException("The rich text processor failed", e);
        }
    }
}
