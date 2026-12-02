package nl.michaelmetternich.brxm.markdownimport.markdown;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MarkdownRendererTest {

    @Test
    void rendersHeadingsAndParagraphs() {
        assertEquals("<h1>Title</h1>\n<p>Some text.</p>", MarkdownRenderer.toHtml("# Title\n\nSome text.\n"));
    }

    @Test
    void rendersListsLinksAndEmphasis() {
        String html = MarkdownRenderer.toHtml("- one\n- **two**\n\n[site](https://example.org) and *em*");
        assertTrue(html.contains("<ul>"));
        assertTrue(html.contains("<li><strong>two</strong></li>"));
        assertTrue(html.contains("href=\"https://example.org\">site</a>"));
        assertTrue(html.contains("<em>em</em>"));
    }

    @Test
    void doesNotAddNofollowToLinks() {
        assertEquals("<p><a href=\"/articles/other/\">other</a></p>", MarkdownRenderer.toHtml("[other](/articles/other/)"));
    }

    @Test
    void rendersTables() {
        String html = MarkdownRenderer.toHtml("| a | b |\n|---|---|\n| 1 | 2 |\n");
        assertTrue(html.contains("<table>"));
        assertTrue(html.contains("<th>a</th>"));
        assertTrue(html.contains("<td>2</td>"));
    }

    @Test
    void dropsJavascriptUrls() {
        String html = MarkdownRenderer.toHtml("[x](javascript:alert(1))");
        assertFalse(html.contains("javascript:"));
    }

    @Test
    void emptyBodyGivesEmptyHtml() {
        assertEquals("", MarkdownRenderer.toHtml(""));
        assertEquals("", MarkdownRenderer.toHtml("\n\n"));
    }
}
