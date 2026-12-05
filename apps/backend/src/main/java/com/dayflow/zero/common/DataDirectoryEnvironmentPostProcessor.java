package com.dayflow.zero.common;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Locale;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;

/**
 * Ensures the local DayFlow Zero data directory structure exists with restrictive
 * POSIX permissions (0700) BEFORE HikariCP / SQLite JDBC initializes the DataSource.
 */
public class DataDirectoryEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    public static final List<String> REQUIRED_SUBDIRS = List.of("db", "vault", "backups", "logs");

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String configuredDir = environment.getProperty("dayflow.data-dir");
        Path root = (configuredDir != null && !configuredDir.isBlank())
                ? Path.of(configuredDir)
                : resolveDefaultDataDir();

        initializeDataDirectory(root);
    }

    public static Path resolveDefaultDataDir() {
        String envDir = System.getenv("DAYFLOW_DATA_DIR");
        if (envDir != null && !envDir.isBlank()) {
            return Path.of(envDir);
        }
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String home = System.getProperty("user.home", ".");
        if (os.contains("mac")) {
            return Path.of(home, "Library", "Application Support", "DayFlowZero");
        }
        if (os.contains("win")) {
            String localAppData = System.getenv("LOCALAPPDATA");
            if (localAppData != null && !localAppData.isBlank()) {
                return Path.of(localAppData, "DayFlowZero");
            }
            return Path.of(home, "AppData", "Local", "DayFlowZero");
        }
        String xdg = System.getenv("XDG_DATA_HOME");
        if (xdg != null && !xdg.isBlank()) {
            return Path.of(xdg, "dayflow-zero");
        }
        return Path.of(home, ".local", "share", "dayflow-zero");
    }

    public static void initializeDataDirectory(Path root) {
        try {
            createRestrictedDirectory(root);
            for (String subdir : REQUIRED_SUBDIRS) {
                createRestrictedDirectory(root.resolve(subdir));
            }
        } catch (IOException e) {
            throw new IllegalStateException("Failed to initialize DayFlow data directory at " + root, e);
        }
    }

    private static void createRestrictedDirectory(Path dir) throws IOException {
        Files.createDirectories(dir);
        if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
            Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("rwx------"));
        }
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
