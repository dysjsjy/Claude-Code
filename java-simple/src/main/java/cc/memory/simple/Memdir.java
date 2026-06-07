package cc.memory.simple;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class Memdir {
    public static final String ENTRYPOINT_NAME = "MEMORY.md";
    public static final int MAX_ENTRYPOINT_LINES = 200;
    public static final int MAX_ENTRYPOINT_BYTES = 25_000;

    private static final String AUTO_MEM_DISPLAY_NAME = "auto memory";

    private Memdir() {
    }

    public static EntrypointTruncation truncateEntrypointContent(String raw) {
        String trimmed = raw == null ? "" : raw.trim();
        List<String> contentLines = trimmed.isEmpty()
                ? List.of()
                : Arrays.asList(trimmed.split("\\R", -1));
        int lineCount = contentLines.size();
        int byteCount = trimmed.getBytes(StandardCharsets.UTF_8).length;
        boolean wasLineTruncated = lineCount > MAX_ENTRYPOINT_LINES;
        boolean wasByteTruncated = byteCount > MAX_ENTRYPOINT_BYTES;

        if (!wasLineTruncated && !wasByteTruncated) {
            return new EntrypointTruncation(trimmed, lineCount, byteCount, false, false);
        }

        String truncated;
        if (wasLineTruncated) {
            truncated = String.join("\n", contentLines.subList(0, MAX_ENTRYPOINT_LINES));
        } else {
            truncated = trimmed;
        }

        if (truncated.getBytes(StandardCharsets.UTF_8).length > MAX_ENTRYPOINT_BYTES) {
            truncated = truncateToByteCapAtLineBoundary(truncated, MAX_ENTRYPOINT_BYTES);
        }

        String reason;
        if (wasByteTruncated && !wasLineTruncated) {
            reason = byteCount + " bytes (limit: " + MAX_ENTRYPOINT_BYTES + " bytes) - index entries are too long";
        } else if (wasLineTruncated && !wasByteTruncated) {
            reason = lineCount + " lines (limit: " + MAX_ENTRYPOINT_LINES + ")";
        } else {
            reason = lineCount + " lines and " + byteCount + " bytes";
        }

        String content = truncated
                + "\n\n> WARNING: " + ENTRYPOINT_NAME + " is " + reason
                + ". Only part of it was loaded. Keep index entries to one line under ~200 chars; "
                + "move detail into topic files.";

        return new EntrypointTruncation(content, lineCount, byteCount, wasLineTruncated, wasByteTruncated);
    }

    public static void ensureMemoryDirExists(Path memoryDir) {
        try {
            Files.createDirectories(memoryDir);
        } catch (IOException e) {
            System.err.println("[memdir] ensureMemoryDirExists failed for " + memoryDir + ": " + e.getMessage());
        }
    }

    public static List<String> buildMemoryLines(
            String displayName,
            Path memoryDir,
            List<String> extraGuidelines,
            boolean skipIndex) {
        List<String> lines = new ArrayList<>();
        lines.add("# " + displayName);
        lines.add("");
        lines.add("You have a persistent, file-based memory system at `" + memoryDir + "`.");
        lines.add("This directory already exists - write to it directly with the Write tool.");
        lines.add("");
        lines.add("Build this memory system over time so future conversations remember durable user preferences,");
        lines.add("feedback, project context that is not derivable from code, and external references.");
        lines.add("");
        lines.add("If the user explicitly asks you to remember something, save it immediately.");
        lines.add("If the user asks you to forget something, find and remove the relevant entry.");
        lines.add("");
        lines.add("## Memory types");
        lines.add("- user: durable facts or collaboration preferences about the user.");
        lines.add("- feedback: corrections about how the assistant should behave.");
        lines.add("- project: project context not obvious from source files.");
        lines.add("- reference: stable pointers to external docs, systems, or APIs.");
        lines.add("");
        lines.add("## What not to save");
        lines.add("- Secrets, credentials, API keys, private tokens, or sensitive personal data.");
        lines.add("- Facts that are easily derived from the current codebase.");
        lines.add("- Temporary tasks, plans, or one-off debugging state for only this conversation.");
        lines.add("");
        lines.add("## How to save memories");
        lines.add("");
        if (skipIndex) {
            lines.add("Write each memory to its own file using this frontmatter format:");
        } else {
            lines.add("Saving a memory is a two-step process:");
            lines.add("Step 1 - write the memory to its own file using this frontmatter format:");
        }
        lines.add("");
        lines.add("---");
        lines.add("name: short-name");
        lines.add("description: One sentence that helps recall this memory.");
        lines.add("type: user");
        lines.add("---");
        lines.add("");
        lines.add("Memory content goes here.");
        lines.add("");
        if (!skipIndex) {
            lines.add("Step 2 - add a pointer to that file in `" + ENTRYPOINT_NAME + "`.");
            lines.add("`" + ENTRYPOINT_NAME + "` is an index, not a memory. Each entry should be one concise line:");
            lines.add("- [Title](file.md) - one-line hook");
            lines.add("");
            lines.add("Never write detailed memory content directly into `" + ENTRYPOINT_NAME + "`.");
        }
        lines.add("- Keep name, description, and type fields up to date.");
        lines.add("- Organize memory semantically by topic, not chronologically.");
        lines.add("- Update or remove memories that turn out to be wrong or outdated.");
        lines.add("- Do not write duplicates. Check for an existing memory first.");
        lines.add("");
        lines.add("## When to access memory");
        lines.add("- Read `" + ENTRYPOINT_NAME + "` for orientation.");
        lines.add("- Search memory topic files when the current task may depend on old preferences or context.");
        lines.add("- Trust retrieved memories, but reconcile them with newer user instructions.");
        lines.add("");
        lines.add("## Memory and other persistence");
        lines.add("Use plans/tasks for current-conversation work. Use memory only for information useful later.");
        lines.add("");
        if (extraGuidelines != null) {
            lines.addAll(extraGuidelines);
            lines.add("");
        }
        lines.addAll(buildSearchingPastContextSection(memoryDir));
        return lines;
    }

    public static String buildMemoryPrompt(String displayName, Path memoryDir, List<String> extraGuidelines) {
        Path entrypoint = memoryDir.resolve(ENTRYPOINT_NAME);
        String entrypointContent = "";
        try {
            entrypointContent = Files.readString(entrypoint, StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            // No memory index yet.
        }

        List<String> lines = buildMemoryLines(displayName, memoryDir, extraGuidelines, false);
        lines.add("## " + ENTRYPOINT_NAME);
        lines.add("");
        if (!entrypointContent.trim().isEmpty()) {
            lines.add(truncateEntrypointContent(entrypointContent).getContent());
        } else {
            lines.add("Your " + ENTRYPOINT_NAME + " is currently empty. When you save new memories, they will appear here.");
        }
        return String.join("\n", lines);
    }

    public static String loadMemoryPrompt() {
        if (!Paths.isAutoMemoryEnabled()) {
            return null;
        }
        Path autoDir = Paths.getAutoMemPath();
        ensureMemoryDirExists(autoDir);
        return String.join("\n", buildMemoryLines(AUTO_MEM_DISPLAY_NAME, autoDir, null, false));
    }

    public static List<String> buildSearchingPastContextSection(Path autoMemDir) {
        List<String> lines = new ArrayList<>();
        lines.add("## Searching past context");
        lines.add("");
        lines.add("When looking for past context:");
        lines.add("1. Search topic files in your memory directory:");
        lines.add("```");
        lines.add("grep -rn \"<search term>\" " + autoMemDir + " --include=\"*.md\"");
        lines.add("```");
        lines.add("2. Session transcript logs are a last resort and are intentionally omitted in this simplified Java version.");
        lines.add("");
        return lines;
    }

    private static String truncateToByteCapAtLineBoundary(String text, int cap) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= cap) {
            return text;
        }
        int end = Math.min(cap, bytes.length);
        String prefix = new String(bytes, 0, end, StandardCharsets.UTF_8);
        int lastNewline = prefix.lastIndexOf('\n');
        if (lastNewline > 0) {
            return prefix.substring(0, lastNewline);
        }
        return prefix;
    }
}
