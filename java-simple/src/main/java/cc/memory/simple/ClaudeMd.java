package cc.memory.simple;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ClaudeMd {
    private static final String MEMORY_INSTRUCTION_PROMPT =
            "Codebase and user instructions are shown below. Be sure to adhere to these instructions. "
                    + "IMPORTANT: These instructions OVERRIDE any default behavior and you MUST follow them exactly as written.";

    private static final int MAX_INCLUDE_DEPTH = 5;
    private static List<MemoryFileInfo> cachedMemoryFiles;

    private ClaudeMd() {
    }

    public static List<MemoryFileInfo> getMemoryFiles() {
        if (cachedMemoryFiles != null) {
            return cachedMemoryFiles;
        }

        List<MemoryFileInfo> result = new ArrayList<>();
        Set<Path> processedPaths = new HashSet<>();

        Path cwd = Paths.getProjectRoot();
        Path userClaude = Paths.getMemoryBaseDir().resolve("CLAUDE.md");
        result.addAll(processMemoryFile(userClaude, MemoryType.User, processedPaths, true, 0, null));

        List<Path> dirs = directoriesFromRootToCwd(cwd);
        for (Path dir : dirs) {
            result.addAll(processMemoryFile(dir.resolve("CLAUDE.md"), MemoryType.Project, processedPaths, false, 0, null));
            result.addAll(processMemoryFile(dir.resolve(".claude").resolve("CLAUDE.md"), MemoryType.Project, processedPaths, false, 0, null));
            result.addAll(processMdRules(dir.resolve(".claude").resolve("rules"), MemoryType.Project, processedPaths, false));
            result.addAll(processMemoryFile(dir.resolve("CLAUDE.local.md"), MemoryType.Local, processedPaths, false, 0, null));
        }

        if (Paths.isAutoMemoryEnabled()) {
            MemoryFileInfo auto = readMemoryFile(Paths.getAutoMemEntrypoint(), MemoryType.AutoMem, null, false);
            if (auto != null && processedPaths.add(normalize(auto.getPath()))) {
                result.add(auto);
            }
        }

        cachedMemoryFiles = List.copyOf(result);
        return cachedMemoryFiles;
    }

    public static void clearMemoryFileCaches() {
        cachedMemoryFiles = null;
    }

    public static List<MemoryFileInfo> filterInjectedMemoryFiles(List<MemoryFileInfo> files) {
        if (!Boolean.getBoolean("cc.memory.skipIndex")) {
            return files;
        }
        List<MemoryFileInfo> filtered = new ArrayList<>();
        for (MemoryFileInfo file : files) {
            if (file.getType() != MemoryType.AutoMem && file.getType() != MemoryType.TeamMem) {
                filtered.add(file);
            }
        }
        return filtered;
    }

    public static String getClaudeMds(List<MemoryFileInfo> memoryFiles) {
        return getClaudeMds(memoryFiles, null);
    }

    public static String getClaudeMds(List<MemoryFileInfo> memoryFiles, MemoryTypeFilter filter) {
        List<String> memories = new ArrayList<>();
        for (MemoryFileInfo file : memoryFiles) {
            if (filter != null && !filter.accept(file.getType())) {
                continue;
            }
            String content = file.getContent().trim();
            if (content.isEmpty()) {
                continue;
            }

            String description;
            if (file.getType() == MemoryType.Project) {
                description = " (project instructions, checked into the codebase)";
            } else if (file.getType() == MemoryType.Local) {
                description = " (user's private project instructions, not checked in)";
            } else if (file.getType() == MemoryType.TeamMem) {
                description = " (shared team memory, synced across the organization)";
            } else if (file.getType() == MemoryType.AutoMem) {
                description = " (user's auto-memory, persists across conversations)";
            } else if (file.getType() == MemoryType.Managed) {
                description = " (managed global instructions)";
            } else {
                description = " (user's private global instructions for all projects)";
            }
            memories.add("Contents of " + file.getPath() + description + ":\n\n" + content);
        }
        if (memories.isEmpty()) {
            return "";
        }
        return MEMORY_INSTRUCTION_PROMPT + "\n\n" + String.join("\n\n", memories);
    }

    public static List<MemoryFileInfo> processMemoryFile(
            Path filePath,
            MemoryType type,
            Set<Path> processedPaths,
            boolean includeExternal,
            int depth,
            Path parent) {
        Path normalized = normalize(filePath);
        if (processedPaths.contains(normalized) || depth > MAX_INCLUDE_DEPTH) {
            return List.of();
        }

        MemoryFileParse parsed = readMemoryFileWithIncludes(filePath, type, parent);
        if (parsed.info == null) {
            return List.of();
        }

        processedPaths.add(normalized);
        List<MemoryFileInfo> result = new ArrayList<>();
        for (Path includePath : parsed.includePaths) {
            if (!includeExternal && isExternal(includePath)) {
                continue;
            }
            result.addAll(processMemoryFile(includePath, type, processedPaths, includeExternal, depth + 1, filePath));
        }
        result.add(parsed.info);
        return result;
    }

    public static List<MemoryFileInfo> processMdRules(
            Path rulesDir,
            MemoryType type,
            Set<Path> processedPaths,
            boolean includeExternal) {
        if (!Files.isDirectory(rulesDir)) {
            return List.of();
        }
        List<MemoryFileInfo> result = new ArrayList<>();
        try {
            Files.walk(rulesDir)
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".md"))
                    .sorted()
                    .forEach(p -> result.addAll(processMemoryFile(p, type, processedPaths, includeExternal, 0, null)));
        } catch (IOException ignored) {
            return List.of();
        }
        return result;
    }

    private static MemoryFileInfo readMemoryFile(Path filePath, MemoryType type, Path parent, boolean includePaths) {
        MemoryFileParse parsed = readMemoryFileWithIncludes(filePath, type, parent);
        return parsed.info;
    }

    private static MemoryFileParse readMemoryFileWithIncludes(Path filePath, MemoryType type, Path parent) {
        try {
            if (!Files.isRegularFile(filePath)) {
                return MemoryFileParse.empty();
            }
            String raw = Files.readString(filePath, StandardCharsets.UTF_8);
            ParsedFrontmatter pf = parseFrontmatterPaths(raw);
            String stripped = stripHtmlComments(pf.content);
            List<Path> includePaths = extractIncludePaths(stripped, filePath.getParent());
            String finalContent = stripped;
            if (type == MemoryType.AutoMem || type == MemoryType.TeamMem) {
                finalContent = Memdir.truncateEntrypointContent(stripped).getContent();
            }
            boolean differs = !finalContent.equals(raw);
            MemoryFileInfo info = new MemoryFileInfo(
                    filePath.toAbsolutePath().normalize(),
                    type,
                    finalContent,
                    parent == null ? null : parent.toAbsolutePath().normalize(),
                    pf.paths,
                    differs,
                    differs ? raw : null);
            return new MemoryFileParse(info, includePaths);
        } catch (IOException ignored) {
            return MemoryFileParse.empty();
        }
    }

    private static ParsedFrontmatter parseFrontmatterPaths(String rawContent) {
        if (rawContent.startsWith("---\n") || rawContent.startsWith("---\r\n")) {
            int start = rawContent.indexOf('\n') + 1;
            int end = rawContent.indexOf("\n---", start);
            if (end >= 0) {
                String frontmatter = rawContent.substring(start, end);
                int contentStart = rawContent.indexOf('\n', end + 1);
                String content = contentStart >= 0 ? rawContent.substring(contentStart + 1) : "";
                Map<String, String> values = parseSimpleYaml(frontmatter);
                List<String> paths = splitPaths(values.get("paths"));
                return new ParsedFrontmatter(content, paths);
            }
        }
        return new ParsedFrontmatter(rawContent, List.of());
    }

    private static Map<String, String> parseSimpleYaml(String text) {
        Map<String, String> map = new HashMap<>();
        for (String line : text.split("\\R")) {
            int colon = line.indexOf(':');
            if (colon <= 0) {
                continue;
            }
            String key = line.substring(0, colon).trim();
            String value = line.substring(colon + 1).trim();
            if ((value.startsWith("\"") && value.endsWith("\""))
                    || (value.startsWith("'") && value.endsWith("'"))) {
                value = value.substring(1, value.length() - 1);
            }
            map.put(key, value);
        }
        return map;
    }

    private static List<String> splitPaths(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        String clean = raw.trim();
        if (clean.startsWith("[") && clean.endsWith("]")) {
            clean = clean.substring(1, clean.length() - 1);
        }
        List<String> result = new ArrayList<>();
        for (String part : clean.split(",")) {
            String p = part.trim();
            if (!p.isEmpty() && !p.equals("**")) {
                result.add(p.endsWith("/**") ? p.substring(0, p.length() - 3) : p);
            }
        }
        return result;
    }

    private static String stripHtmlComments(String content) {
        return content.replaceAll("(?s)^[ \\t]*<!--.*?-->[ \\t]*\\R?", "");
    }

    private static List<Path> extractIncludePaths(String content, Path baseDir) {
        List<Path> result = new ArrayList<>();
        String noCodeBlocks = content.replaceAll("(?s)```.*?```", "");
        Pattern pattern = Pattern.compile("(?:^|\\s)@((?:[^\\s\\\\]|\\\\ )+)");
        Matcher matcher = pattern.matcher(noCodeBlocks);
        while (matcher.find()) {
            String raw = matcher.group(1);
            if (raw == null || raw.isBlank()) {
                continue;
            }
            int hash = raw.indexOf('#');
            if (hash >= 0) {
                raw = raw.substring(0, hash);
            }
            raw = raw.replace("\\ ", " ");
            Path resolved;
            if (raw.startsWith("~/")) {
                resolved = Path.of(System.getProperty("user.home"), raw.substring(2));
            } else {
                Path candidate = Path.of(raw);
                resolved = candidate.isAbsolute() ? candidate : baseDir.resolve(candidate);
            }
            result.add(resolved.toAbsolutePath().normalize());
        }
        return result;
    }

    private static List<Path> directoriesFromRootToCwd(Path cwd) {
        List<Path> dirs = new ArrayList<>();
        Path cursor = cwd;
        while (cursor != null) {
            dirs.add(0, cursor);
            cursor = cursor.getParent();
        }
        return dirs;
    }

    private static boolean isExternal(Path includePath) {
        return !includePath.toAbsolutePath().normalize().startsWith(Paths.getProjectRoot());
    }

    private static Path normalize(Path path) {
        return path.toAbsolutePath().normalize();
    }

    public interface MemoryTypeFilter {
        boolean accept(MemoryType type);
    }

    private static final class ParsedFrontmatter {
        final String content;
        final List<String> paths;

        ParsedFrontmatter(String content, List<String> paths) {
            this.content = content;
            this.paths = paths;
        }
    }

    private static final class MemoryFileParse {
        final MemoryFileInfo info;
        final List<Path> includePaths;

        MemoryFileParse(MemoryFileInfo info, List<Path> includePaths) {
            this.info = info;
            this.includePaths = includePaths;
        }

        static MemoryFileParse empty() {
            return new MemoryFileParse(null, List.of());
        }
    }
}
