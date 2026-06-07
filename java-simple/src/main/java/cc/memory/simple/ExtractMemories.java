package cc.memory.simple;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class ExtractMemories {
    private static String lastMemoryMessageId;
    private static boolean inProgress;

    private ExtractMemories() {
    }

    public static void initExtractMemories() {
        lastMemoryMessageId = null;
        inProgress = false;
    }

    public static List<Path> executeExtractMemories(List<Message> messages) {
        if (!Paths.isAutoMemoryEnabled() || inProgress) {
            return List.of();
        }
        inProgress = true;
        try {
            List<Message> newMessages = messagesSince(messages, lastMemoryMessageId);
            List<Path> written = runExtraction(newMessages);
            if (!messages.isEmpty()) {
                lastMemoryMessageId = messages.get(messages.size() - 1).id();
            }
            return written;
        } finally {
            inProgress = false;
        }
    }

    public static AutoMemCanUseTool createAutoMemCanUseTool(Path memoryDir) {
        return new AutoMemCanUseTool(memoryDir);
    }

    private static List<Path> runExtraction(List<Message> messages) {
        Path memoryDir = Paths.getAutoMemPath();
        Memdir.ensureMemoryDirExists(memoryDir);

        List<String> facts = new ArrayList<>();
        for (Message message : messages) {
            if (!message.modelVisible()) {
                continue;
            }
            facts.addAll(extractRememberRequests(message.content()));
        }
        if (facts.isEmpty()) {
            return List.of();
        }

        List<Path> written = new ArrayList<>();
        for (String fact : facts) {
            try {
                Path topic = writeMemoryTopic(memoryDir, fact);
                updateMemoryIndex(memoryDir.resolve(Memdir.ENTRYPOINT_NAME), topic, fact);
                written.add(topic);
            } catch (IOException e) {
                System.err.println("[extractMemories] failed: " + e.getMessage());
            }
        }
        return written;
    }

    private static List<Message> messagesSince(List<Message> messages, String sinceId) {
        if (sinceId == null) {
            return messages;
        }
        List<Message> result = new ArrayList<>();
        boolean found = false;
        for (Message message : messages) {
            if (found) {
                result.add(message);
            }
            if (message.id().equals(sinceId)) {
                found = true;
            }
        }
        return found ? result : messages;
    }

    private static List<String> extractRememberRequests(String content) {
        List<String> facts = new ArrayList<>();
        for (String line : content.split("\\R")) {
            String trimmed = line.trim();
            String lower = trimmed.toLowerCase(Locale.ROOT);
            if (lower.startsWith("remember:")) {
                facts.add(trimmed.substring("remember:".length()).trim());
            } else if (trimmed.startsWith("请记住：")) {
                facts.add(trimmed.substring("请记住：".length()).trim());
            } else if (trimmed.startsWith("请记住:")) {
                facts.add(trimmed.substring("请记住:".length()).trim());
            }
        }
        facts.removeIf(String::isBlank);
        return facts;
    }

    private static Path writeMemoryTopic(Path memoryDir, String fact) throws IOException {
        String slug = slugify(fact);
        if (slug.isBlank()) {
            slug = "memory";
        }
        if (slug.length() > 48) {
            slug = slug.substring(0, 48);
        }
        Path file = memoryDir.resolve(slug + ".md");
        int suffix = 2;
        while (Files.exists(file)) {
            String existing = Files.readString(file, StandardCharsets.UTF_8);
            if (existing.contains(fact)) {
                return file.toAbsolutePath().normalize();
            }
            file = memoryDir.resolve(slug + "-" + suffix + ".md");
            suffix++;
        }

        String title = titleFromFact(fact);
        String content = "---\n"
                + "name: " + slug + "\n"
                + "description: " + title + "\n"
                + "type: user\n"
                + "---\n\n"
                + fact + "\n";
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return file.toAbsolutePath().normalize();
    }

    private static void updateMemoryIndex(Path index, Path topic, String fact) throws IOException {
        String title = titleFromFact(fact);
        String relative = index.getParent().relativize(topic).toString().replace('\\', '/');
        String line = "- [" + title + "](" + relative + ") - " + oneLineHook(fact);
        String existing = Files.exists(index) ? Files.readString(index, StandardCharsets.UTF_8) : "";
        if (!existing.contains("(" + relative + ")")) {
            Files.writeString(index, existing + (existing.endsWith("\n") || existing.isEmpty() ? "" : "\n") + line + "\n",
                    StandardCharsets.UTF_8);
        }
    }

    private static String slugify(String text) {
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFKD);
        String ascii = normalized.replaceAll("[^\\p{ASCII}]", "");
        String base = ascii.isBlank() ? text : ascii;
        return base.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+", "")
                .replaceAll("-+$", "");
    }

    private static String titleFromFact(String fact) {
        String clean = oneLineHook(fact);
        return clean.length() <= 40 ? clean : clean.substring(0, 40).trim();
    }

    private static String oneLineHook(String fact) {
        String clean = fact.replaceAll("\\s+", " ").trim();
        return clean.length() <= 80 ? clean : clean.substring(0, 80).trim();
    }

    public record Message(String id, String role, String content) {
        public boolean modelVisible() {
            return "user".equals(role) || "assistant".equals(role);
        }
    }

    public static final class AutoMemCanUseTool {
        private final Path memoryDir;

        private AutoMemCanUseTool(Path memoryDir) {
            this.memoryDir = memoryDir.toAbsolutePath().normalize();
        }

        public boolean canRead(String toolName, Path filePath) {
            return "Read".equals(toolName) || "Grep".equals(toolName) || "Glob".equals(toolName);
        }

        public boolean canWrite(String toolName, Path filePath) {
            if (!"Write".equals(toolName) && !"Edit".equals(toolName)) {
                return false;
            }
            Path normalized = filePath.toAbsolutePath().normalize();
            return normalized.startsWith(memoryDir);
        }
    }
}
