package com.intellitrack.config;

import io.github.cdimascio.dotenv.Dotenv;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Loads the local .env file whether the app is started from the Backend folder
 * or from the repository root (e.g. the IDE's Run button).
 */
public final class DotenvLoader {

    private static final String[] CANDIDATE_DIRS = {".", "Backend"};

    private DotenvLoader() {
    }

    public static Dotenv load() {
        for (String dir : CANDIDATE_DIRS) {
            if (Files.isRegularFile(Path.of(dir, ".env"))) {
                return Dotenv.configure().directory(dir).ignoreIfMissing().load();
            }
        }
        return Dotenv.configure().ignoreIfMissing().load();
    }
}
