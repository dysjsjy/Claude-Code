package cc.memory.simple;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

public final class Paths {
    private static final String AUTO_MEM_DIRNAME = "memory";
    private static final String AUTO_MEM_ENTRYPOINT_NAME = "MEMORY.md";

    private static Path cachedAutoMemPath;
    private static Path cachedProjectRoot;

    private Paths() {
    }

    public static boolean isAutoMemoryEnabled() {
        String envVal = System.getenv("CLAUDE_CODE_DISABLE_AUTO_MEMORY");
        if (isEnvTruthy(envVal)) {
            return false;
        }
        if (isEnvDefinedFalsy(envVal)) {
            return true;
        }
        if (isEnvTruthy(System.getenv("CLAUDE_CODE_SIMPLE"))) {
            return false;
        }
        if (isEnvTruthy(System.getenv("CLAUDE_CODE_REMOTE"))
                && blank(System.getenv("CLAUDE_CODE_REMOTE_MEMORY_DIR"))) {
            return false;
        }
        return true;
    }

    public static Path getMemoryBaseDir() {
        String remote = System.getenv("CLAUDE_CODE_REMOTE_MEMORY_DIR");
        if (!blank(remote)) {
            return Path.of(remote).toAbsolutePath().normalize();
        }
        String home = System.getProperty("user.home");
        return Path.of(home, ".claude").toAbsolutePath().normalize();
    }

    public static Path getProjectRoot() {
        String override = System.getProperty("cc.cwd");
        if (!blank(override)) {
            return Path.of(override).toAbsolutePath().normalize();
        }
        Path cwd = Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize();
        Path git = findGitRoot(cwd);
        return git == null ? cwd : git;
    }

    public static Path getAutoMemPath() {
        Path projectRoot = getProjectRoot();
        if (cachedAutoMemPath != null && projectRoot.equals(cachedProjectRoot)) {
            return cachedAutoMemPath;
        }

        Path override = getAutoMemPathOverride();
        cachedProjectRoot = projectRoot;
        if (override != null) {
            cachedAutoMemPath = override;
            return cachedAutoMemPath;
        }

        Path projectsDir = getMemoryBaseDir().resolve("projects");
        cachedAutoMemPath = projectsDir.resolve(sanitizePath(projectRoot.toString())).resolve(AUTO_MEM_DIRNAME)
                .toAbsolutePath().normalize();
        return cachedAutoMemPath;
    }

    public static Path getAutoMemEntrypoint() {
        return getAutoMemPath().resolve(AUTO_MEM_ENTRYPOINT_NAME).toAbsolutePath().normalize();
    }

    public static boolean isAutoMemPath(Path absolutePath) {
        Path normalizedPath = absolutePath.toAbsolutePath().normalize();
        return normalizedPath.startsWith(getAutoMemPath());
    }

    public static void clearCache() {
        cachedAutoMemPath = null;
        cachedProjectRoot = null;
    }

    static boolean isEnvTruthy(String value) {
        if (value == null) {
            return false;
        }
        String v = value.trim().toLowerCase(Locale.ROOT);
        return v.equals("1") || v.equals("true") || v.equals("yes") || v.equals("on");
    }

    static boolean isEnvDefinedFalsy(String value) {
        if (value == null) {
            return false;
        }
        String v = value.trim().toLowerCase(Locale.ROOT);
        return v.equals("0") || v.equals("false") || v.equals("no") || v.equals("off");
    }

    private static Path getAutoMemPathOverride() {
        String raw = System.getenv("CLAUDE_COWORK_MEMORY_PATH_OVERRIDE");
        if (blank(raw)) {
            raw = System.getProperty("cc.memory.path");
        }
        if (blank(raw)) {
            return null;
        }
        Path path = Path.of(raw).toAbsolutePath().normalize();
        if (!path.isAbsolute()) {
            return null;
        }
        return path;
    }

    private static Path findGitRoot(Path start) {
        Path cursor = start;
        while (cursor != null) {
            if (Files.isDirectory(cursor.resolve(".git")) || Files.isRegularFile(cursor.resolve(".git"))) {
                return cursor;
            }
            cursor = cursor.getParent();
        }
        return null;
    }

    private static String sanitizePath(String value) {
        String s = value.replace('\\', '-').replace('/', '-').replace(':', '-');
        s = s.replaceAll("[^A-Za-z0-9._-]", "-");
        return s.replaceAll("-+", "-");
    }

    private static boolean blank(String s) {
        return s == null || s.trim().isEmpty();
    }
}
