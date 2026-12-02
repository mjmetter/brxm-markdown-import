package nl.michaelmetternich.brxm.markdownimport.markdown;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;

import nl.michaelmetternich.brxm.markdownimport.ImportException;

/** Splits a Markdown file into its YAML front matter (a flat mapping) and the body. */
public final class FrontMatterParser {

    private static final String CODE = "invalid-front-matter";

    private static final ObjectMapper YAML = YAMLMapper.builder(new YAMLFactory())
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
            .build();

    private FrontMatterParser() {
    }

    public static ParsedMarkdown parse(String markdown) {
        String text = markdown.startsWith("﻿") ? markdown.substring(1) : markdown;
        String[] lines = text.split("\r?\n", -1);
        if (!lines[0].stripTrailing().equals("---")) {
            throw invalid("The file must start with a '---' line and YAML front matter");
        }
        int end = -1;
        for (int i = 1; i < lines.length; i++) {
            String line = lines[i].stripTrailing();
            if (line.equals("---") || line.equals("...")) {
                end = i;
                break;
            }
        }
        if (end < 0) {
            throw invalid("The front matter is not closed by a '---' line");
        }
        List<String> all = Arrays.asList(lines);
        String yaml = String.join("\n", all.subList(1, end));
        String body = String.join("\n", all.subList(end + 1, lines.length));
        return new ParsedMarkdown(readMapping(yaml), body);
    }

    private static Map<String, Object> readMapping(String yaml) {
        JsonNode root;
        try {
            root = YAML.readTree(yaml);
        } catch (IOException e) {
            String message = e instanceof JsonProcessingException jpe
                    ? jpe.getOriginalMessage() : e.getMessage();
            throw invalid("The front matter is not valid YAML: " + message);
        }
        if (root == null || !root.isObject()) {
            throw invalid("The front matter must be a mapping of keys to values");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        root.fields().forEachRemaining(e -> result.put(e.getKey(), value(e.getKey(), e.getValue())));
        return result;
    }

    private static Object value(String key, JsonNode node) {
        if (node.isArray()) {
            List<Object> items = new ArrayList<>();
            for (JsonNode item : node) {
                items.add(scalar(key, item));
            }
            return items;
        }
        return scalar(key, node);
    }

    private static Object scalar(String key, JsonNode node) {
        if (node.isTextual()) {
            return node.asText();
        }
        if (node.isBoolean()) {
            return node.asBoolean();
        }
        if (node.isIntegralNumber() && node.canConvertToLong()) {
            return node.asLong();
        }
        if (node.isFloatingPointNumber()) {
            return node.asDouble();
        }
        throw invalid("The value of '" + key + "' must be a text, number, boolean or a list of those");
    }

    private static ImportException invalid(String message) {
        return ImportException.badRequest(CODE, message);
    }
}
