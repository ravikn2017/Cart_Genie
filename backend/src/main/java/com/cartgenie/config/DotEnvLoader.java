package com.cartgenie.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public final class DotEnvLoader {

    private DotEnvLoader() {
    }

    public static void loadRepoRoot() {
        loadIfPresent(Path.of(".env"));
        loadIfPresent(Path.of("..", ".env"));
    }

    static void loadIfPresent(Path path) {
        if (!Files.isRegularFile(path)) {
            return;
        }
        try {
            List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
            for (String line : lines) {
                apply(line);
            }
        } catch (IOException ignored) {
            // Local .env is optional. Missing AGENT_RECORDER_KEY still refuses record posts.
        }
    }

    private static void apply(String rawLine) {
        String line = rawLine.trim();
        if (line.isEmpty() || line.startsWith("#") || !line.contains("=")) {
            return;
        }
        int split = line.indexOf('=');
        String name = line.substring(0, split).trim();
        if (name.isEmpty() || System.getenv(name) != null || System.getProperty(name) != null) {
            return;
        }
        String value = unquote(line.substring(split + 1).trim());
        System.setProperty(name, value);
    }

    private static String unquote(String value) {
        if (value.length() >= 2) {
            char first = value.charAt(0);
            char last = value.charAt(value.length() - 1);
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                return value.substring(1, value.length() - 1);
            }
        }
        return value;
    }
}
