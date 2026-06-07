package cc.memory.simple;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

public final class MemoryDemo {
    private MemoryDemo() {
    }

    public static void main(String[] args) throws Exception {
        Path repoRoot = Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize();
        Path demoWork = repoRoot.resolve("java-simple").resolve("demo-work");
        Path demoMemory = repoRoot.resolve("java-simple").resolve("demo-memory");

        setupDemoFiles(demoWork, demoMemory);

        System.setProperty("cc.cwd", demoWork.toString());
        System.setProperty("cc.memory.path", demoMemory.toString());
        Paths.clearCache();
        ClaudeMd.clearMemoryFileCaches();
        ExtractMemories.initExtractMemories();

        System.out.println("=== loadMemoryPrompt ===");
        String memoryPrompt = Memdir.loadMemoryPrompt();
        System.out.println(firstChars(memoryPrompt, 1200));

        System.out.println("\n=== getUserContext / getClaudeMds ===");
        Map<String, String> userContext = Context.getUserContext();
        System.out.println(firstChars(userContext.get("claudeMd"), 1600));

        System.out.println("\n=== scanMemoryFiles ===");
        List<MemoryHeader> headers = MemoryScan.scanMemoryFiles(Paths.getAutoMemPath());
        System.out.println(MemoryScan.formatMemoryManifest(headers));

        System.out.println("\n=== findRelevantMemories ===");
        List<FindRelevantMemories.RelevantMemory> relevant =
                FindRelevantMemories.findRelevantMemories("debug memory smoke test", Paths.getAutoMemPath());
        for (FindRelevantMemories.RelevantMemory memory : relevant) {
            System.out.println(memory);
        }

        System.out.println("\n=== executeExtractMemories ===");
        List<ExtractMemories.Message> messages = List.of(
                new ExtractMemories.Message("1", "user", "请记住：我学习 cc memory 时喜欢先写单文件 smoke test，再做全链路调试。"),
                new ExtractMemories.Message("2", "assistant", "已记录。")
        );
        List<Path> written = ExtractMemories.executeExtractMemories(messages);
        for (Path path : written) {
            System.out.println("written: " + path);
        }

        ClaudeMd.clearMemoryFileCaches();
        System.out.println("\n=== getUserContext after extraction ===");
        System.out.println(firstChars(Context.getUserContext().get("claudeMd"), 1800));
    }

    private static void setupDemoFiles(Path demoWork, Path demoMemory) throws IOException {
        Files.createDirectories(demoWork.resolve(".claude").resolve("rules"));
        Files.createDirectories(demoMemory);

        writeIfMissing(demoWork.resolve("CLAUDE.md"),
                "# Demo Project Instructions\n\n"
                        + "Use Java standard library for the simple memory implementation.\n"
                        + "@./docs-extra.md\n");
        writeIfMissing(demoWork.resolve("docs-extra.md"),
                "Included instruction: keep debug examples small and runnable.\n");
        writeIfMissing(demoWork.resolve(".claude").resolve("rules").resolve("testing.md"),
                "---\npaths: [\"**/*.java\"]\n---\nAlways compile Java demo code after changes.\n");
        writeIfMissing(demoMemory.resolve(Memdir.ENTRYPOINT_NAME),
                "- [Debug style](debug-style.md) - User likes smoke tests before full-chain debugging.\n");
        writeIfMissing(demoMemory.resolve("debug-style.md"),
                "---\n"
                        + "name: debug-style\n"
                        + "description: User debugging preference for cc memory study.\n"
                        + "type: user\n"
                        + "---\n\n"
                        + "The user likes writing a small focused test first, then doing full-chain debugging.\n");
    }

    private static void writeIfMissing(Path path, String content) throws IOException {
        if (!Files.exists(path)) {
            Files.writeString(path, content, StandardCharsets.UTF_8);
        }
    }

    private static String firstChars(String value, int max) {
        if (value == null) {
            return "";
        }
        if (value.length() <= max) {
            return value;
        }
        return value.substring(0, max) + "\n... (truncated in demo)";
    }
}
