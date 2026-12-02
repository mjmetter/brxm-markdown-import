package nl.michaelmetternich.brxm.markdownimport.markdown;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;

import org.junit.jupiter.api.Test;

import nl.michaelmetternich.brxm.markdownimport.ImportException;

class FrontMatterParserTest {

    private static void assertInvalid(String markdown) {
        ImportException e = assertThrows(ImportException.class, () -> FrontMatterParser.parse(markdown));
        assertEquals(400, e.status());
        assertEquals("invalid-front-matter", e.code());
    }

    @Test
    void parsesKeysAndBody() {
        ParsedMarkdown parsed = FrontMatterParser.parse(
                "---\ntitle: Hello\ncount: 3\nratio: 1.5\nflag: true\ntags: [a, b]\n---\n# Heading\n\nText\n");
        assertEquals("Hello", parsed.frontMatter().get("title"));
        assertEquals(3L, parsed.frontMatter().get("count"));
        assertEquals(1.5, parsed.frontMatter().get("ratio"));
        assertEquals(true, parsed.frontMatter().get("flag"));
        assertEquals(List.of("a", "b"), parsed.frontMatter().get("tags"));
        assertEquals("# Heading\n\nText\n", parsed.body());
    }

    @Test
    void rejectsMissingFrontMatter() {
        assertInvalid("# Just a heading\n");
    }

    @Test
    void rejectsUnterminatedFrontMatter() {
        assertInvalid("---\ntitle: Hello\n\nbody\n");
    }

    @Test
    void rejectsNonMappingYaml() {
        assertInvalid("---\n- a\n- b\n---\nbody");
        assertInvalid("---\n---\nbody");
    }

    @Test
    void rejectsNestedMapValue() {
        assertInvalid("---\nauthor:\n  name: x\n---\nbody");
    }

    @Test
    void rejectsDuplicateKey() {
        assertInvalid("---\ntitle: a\ntitle: b\n---\nbody");
    }

    @Test
    void keepsDatesAsStrings() {
        ParsedMarkdown parsed = FrontMatterParser.parse("---\ndate: 2026-12-02\nat: 2026-12-02T10:00:00+01:00\n---\n");
        assertEquals("2026-12-02", parsed.frontMatter().get("date"));
        assertEquals("2026-12-02T10:00:00+01:00", parsed.frontMatter().get("at"));
        assertEquals("", parsed.body());
    }

    @Test
    void stripsByteOrderMark() {
        assertEquals("x", FrontMatterParser.parse("﻿---\na: x\n---\nbody").frontMatter().get("a"));
    }

    @Test
    void keepsHorizontalRuleInBody() {
        ParsedMarkdown parsed = FrontMatterParser.parse("---\na: b\n---\none\n\n---\n\ntwo");
        assertEquals("one\n\n---\n\ntwo", parsed.body());
    }

    @Test
    void handlesWindowsLineEndings() {
        ParsedMarkdown parsed = FrontMatterParser.parse("---\r\na: b\r\n---\r\nbody");
        assertEquals("b", parsed.frontMatter().get("a"));
        assertEquals("body", parsed.body());
    }
}
