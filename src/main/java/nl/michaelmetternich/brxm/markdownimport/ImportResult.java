package nl.michaelmetternich.brxm.markdownimport;

import java.util.List;

public record ImportResult(String id, String path, String type, String name, String displayName,
                           boolean created, boolean published, List<String> warnings) {
}
