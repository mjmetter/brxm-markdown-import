package nl.michaelmetternich.brxm.markdownimport.markdown;

import java.util.Map;

public record ParsedMarkdown(Map<String, Object> frontMatter, String body) {
}
