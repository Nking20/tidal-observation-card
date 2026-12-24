package com.trs.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.google.gson.internal.Streams;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Small helper for reading JSON5-style config files with line/block comments and trailing commas.
 * This is intentionally limited to the features needed by the mod's config files.
 */
public final class ConfigJson5 {
    private static final Gson PRETTY_JSON = new GsonBuilder().setPrettyPrinting()
            .disableHtmlEscaping().serializeNulls().create();

    private ConfigJson5() {}

    /** Keep existing JSON5 files authoritative. Use JSON when creating a new config. */
    public static Path configPath(Path directory, String baseName) {
        Path json5 = directory.resolve(baseName + ".json5");
        return Files.exists(json5) ? json5 : directory.resolve(baseName + ".json");
    }

    static boolean isJsonFile(Path path) {
        return path.getFileName().toString().endsWith(".json");
    }

    static String formatDefault(Path path, String template) {
        return isJsonFile(path) ? formatJson(JsonParser.parseString(toStrictJson(template))) : template;
    }

    static String normalizeEditedFile(Path path, String raw) throws IOException {
        if (!isJsonFile(path)) return raw;
        try (JsonReader reader = new JsonReader(new StringReader(raw))) {
            JsonElement parsed = Streams.parse(reader);
            if (reader.peek() != JsonToken.END_DOCUMENT) throw new IllegalArgumentException("Expected one JSON document");
            return formatJson(parsed);
        }
    }

    static String formatJson(JsonElement root) {
        return PRETTY_JSON.toJson(root) + System.lineSeparator();
    }

    public static JsonElement parse(Path path) throws IOException {
        String raw = Files.readString(path, StandardCharsets.UTF_8);
        return JsonParser.parseString(toStrictJson(raw));
    }

    public static String toStrictJson(String raw) {
        return removeTrailingCommas(stripComments(raw));
    }

    private static String stripComments(String input) {
        StringBuilder out = new StringBuilder(input.length());
        boolean inString = false;
        boolean escaping = false;
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (inString) {
                out.append(c);
                if (escaping) {
                    escaping = false;
                } else if (c == '\\') {
                    escaping = true;
                } else if (c == '"') {
                    inString = false;
                }
                continue;
            }

            if (c == '"') {
                inString = true;
                out.append(c);
                continue;
            }

            if (c == '/' && i + 1 < input.length()) {
                char next = input.charAt(i + 1);
                if (next == '/') {
                    i += 2;
                    while (i < input.length() && input.charAt(i) != '\n' && input.charAt(i) != '\r') {
                        i++;
                    }
                    if (i < input.length()) {
                        out.append(input.charAt(i));
                    }
                    continue;
                }
                if (next == '*') {
                    i += 2;
                    while (i + 1 < input.length() && !(input.charAt(i) == '*' && input.charAt(i + 1) == '/')) {
                        i++;
                    }
                    i++; // Skip '/'
                    continue;
                }
            }

            out.append(c);
        }
        return out.toString();
    }

    private static String removeTrailingCommas(String input) {
        StringBuilder out = new StringBuilder(input.length());
        boolean inString = false;
        boolean escaping = false;
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (inString) {
                out.append(c);
                if (escaping) {
                    escaping = false;
                } else if (c == '\\') {
                    escaping = true;
                } else if (c == '"') {
                    inString = false;
                }
                continue;
            }

            if (c == '"') {
                inString = true;
                out.append(c);
                continue;
            }

            if (c == ',') {
                int j = i + 1;
                while (j < input.length() && Character.isWhitespace(input.charAt(j))) {
                    j++;
                }
                if (j < input.length()) {
                    char next = input.charAt(j);
                    if (next == '}' || next == ']') {
                        continue;
                    }
                }
            }

            out.append(c);
        }
        return out.toString();
    }
}
