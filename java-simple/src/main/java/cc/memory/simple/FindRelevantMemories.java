package cc.memory.simple;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class FindRelevantMemories {
    private FindRelevantMemories() {
    }

    public static List<RelevantMemory> findRelevantMemories(String query, Path memoryDir) {
        return findRelevantMemories(query, memoryDir, List.of(), Set.of());
    }

    public static List<RelevantMemory> findRelevantMemories(
            String query,
            Path memoryDir,
            List<String> recentTools,
            Set<Path> alreadySurfaced) {
        List<MemoryHeader> memories = MemoryScan.scanMemoryFiles(memoryDir);
        if (memories.isEmpty()) {
            return List.of();
        }

        Set<String> queryTerms = tokenize(query + " " + String.join(" ", recentTools));
        List<ScoredMemory> scored = new ArrayList<>();
        for (MemoryHeader memory : memories) {
            if (alreadySurfaced.contains(memory.getFilePath())) {
                continue;
            }
            int score = score(memory, queryTerms);
            if (score > 0) {
                scored.add(new ScoredMemory(memory, score));
            }
        }

        scored.sort(Comparator
                .comparingInt(ScoredMemory::score).reversed()
                .thenComparingLong(s -> -s.header().getMtimeMs()));

        List<RelevantMemory> selected = new ArrayList<>();
        for (int i = 0; i < Math.min(5, scored.size()); i++) {
            MemoryHeader h = scored.get(i).header();
            selected.add(new RelevantMemory(h.getFilePath(), h.getMtimeMs()));
        }
        return selected;
    }

    private static int score(MemoryHeader memory, Set<String> queryTerms) {
        String haystack = (memory.getFilename() + " "
                + nullToEmpty(memory.getDescription()) + " "
                + nullToEmpty(memory.getType())).toLowerCase(Locale.ROOT);
        int score = 0;
        for (String term : queryTerms) {
            if (term.length() < 3) {
                continue;
            }
            if (haystack.contains(term)) {
                score += 1;
            }
        }
        return score;
    }

    private static Set<String> tokenize(String text) {
        Set<String> terms = new HashSet<>();
        for (String part : text.toLowerCase(Locale.ROOT).split("[^a-z0-9_\\u4e00-\\u9fa5]+")) {
            if (!part.isBlank()) {
                terms.add(part);
            }
        }
        return terms;
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    public static final class RelevantMemory {
        private final Path path;
        private final long mtimeMs;

        public RelevantMemory(Path path, long mtimeMs) {
            this.path = path;
            this.mtimeMs = mtimeMs;
        }

        public Path getPath() {
            return path;
        }

        public long getMtimeMs() {
            return mtimeMs;
        }

        @Override
        public String toString() {
            return "RelevantMemory{" +
                    "path=" + path +
                    ", mtimeMs=" + mtimeMs +
                    '}';
        }
    }

    private record ScoredMemory(MemoryHeader header, int score) {
    }
}
