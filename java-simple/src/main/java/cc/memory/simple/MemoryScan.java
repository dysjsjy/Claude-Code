package cc.memory.simple;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class MemoryScan {
    private static final int MAX_MEMORY_FILES = 200;
    private static final int FRONTMATTER_MAX_LINES = 30;

    private MemoryScan() {
    }

    public static List<MemoryHeader> scanMemoryFiles(Path memoryDir) {
        if (!Files.isDirectory(memoryDir)) {
            return List.of();
        }

        List<MemoryHeader> headers = new ArrayList<>();
        try {
            Files.walk(memoryDir)
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".md"))
                    .filter(p -> !p.getFileName().toString().equals(Memdir.ENTRYPOINT_NAME))
                    .forEach(p -> {
                        MemoryHeader header = readHeader(memoryDir, p);
                        if (header != null) {
                            headers.add(header);
                        }
                    });
        } catch (IOException ignored) {
            return List.of();
        }

        headers.sort(Comparator.comparingLong(MemoryHeader::getMtimeMs).reversed());
        if (headers.size() > MAX_MEMORY_FILES) {
            return new ArrayList<>(headers.subList(0, MAX_MEMORY_FILES));
        }
        return headers;
    }

    public static String formatMemoryManifest(List<MemoryHeader> memories) {
        List<String> lines = new ArrayList<>();
        for (MemoryHeader memory : memories) {
            String tag = memory.getType() == null ? "" : "[" + memory.getType() + "] ";
            String ts = Instant.ofEpochMilli(memory.getMtimeMs()).toString();
            if (memory.getDescription() == null || memory.getDescription().isBlank()) {
                lines.add("- " + tag + memory.getFilename() + " (" + ts + ")");
            } else {
                lines.add("- " + tag + memory.getFilename() + " (" + ts + "): " + memory.getDescription());
            }
        }
        return String.join("\n", lines);
    }

    private static MemoryHeader readHeader(Path memoryDir, Path file) {
        try {
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            StringBuilder firstLines = new StringBuilder();
            for (int i = 0; i < Math.min(lines.size(), FRONTMATTER_MAX_LINES); i++) {
                firstLines.append(lines.get(i)).append('\n');
            }
            Map<String, String> frontmatter = parseFrontmatter(firstLines.toString());
            FileTime mtime = Files.getLastModifiedTime(file);
            String filename = memoryDir.relativize(file).toString().replace('\\', '/');
            return new MemoryHeader(
                    filename,
                    file.toAbsolutePath().normalize(),
                    mtime.toMillis(),
                    frontmatter.get("description"),
                    frontmatter.get("type"));
        } catch (IOException ignored) {
            return null;
        }
    }

    private static Map<String, String> parseFrontmatter(String text) {
        Map<String, String> map = new HashMap<>();
        if (!text.startsWith("---")) {
            return map;
        }
        String[] lines = text.split("\\R");
        for (int i = 1; i < lines.length; i++) {
            String line = lines[i];
            if (line.equals("---")) {
                break;
            }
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
}
