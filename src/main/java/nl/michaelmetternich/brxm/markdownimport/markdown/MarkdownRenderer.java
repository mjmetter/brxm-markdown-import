package nl.michaelmetternich.brxm.markdownimport.markdown;

import java.util.List;

import org.commonmark.Extension;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.node.Link;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;

public final class MarkdownRenderer {

    private static final List<Extension> EXTENSIONS = List.of(TablesExtension.create());
    private static final Parser PARSER = Parser.builder().extensions(EXTENSIONS).build();
    private static final HtmlRenderer RENDERER = HtmlRenderer.builder()
            .extensions(EXTENSIONS)
            .sanitizeUrls(true)
            // sanitizeUrls also marks every link rel="nofollow", which is wrong for links between a site's own pages
            .attributeProviderFactory(context -> (node, tagName, attributes) -> {
                if (node instanceof Link && "nofollow".equals(attributes.get("rel"))) {
                    attributes.remove("rel");
                }
            })
            .build();

    private MarkdownRenderer() {
    }

    public static String toHtml(String markdown) {
        return RENDERER.render(PARSER.parse(markdown)).strip();
    }
}
