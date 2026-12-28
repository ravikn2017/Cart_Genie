package com.cartgenie.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Copies values from a local {@code .env} file into system properties, so Spring can resolve them.
 */
public final class DotEnvLoader {

    private DotEnvLoader() {
    }

    /**
     * Loads {@code .env} from the working directory and then from its parent. This finds the
     * repo-root file whether the API starts from the repo root or from {@code backend/}.
     *
     * <p>A value that is already set is never replaced, so the working directory wins over the
     * parent.
     */
    public static void loadRepoRoot() {
        loadIfPresent(Path.of(".env"));
        loadIfPresent(Path.of("..", ".env"));
    }

    /**
     * Loads one file. A missing or unreadable file is ignored.
     *
     * @param path file to read
     */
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
        // Real environment variables and -D system properties take priority over the file.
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
