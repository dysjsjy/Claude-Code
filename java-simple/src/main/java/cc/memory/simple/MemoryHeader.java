package cc.memory.simple;

import java.nio.file.Path;

public final class MemoryHeader {
    private final String filename;
    private final Path filePath;
    private final long mtimeMs;
    private final String description;
    private final String type;

    public MemoryHeader(String filename, Path filePath, long mtimeMs, String description, String type) {
        this.filename = filename;
        this.filePath = filePath;
        this.mtimeMs = mtimeMs;
        this.description = description;
        this.type = type;
    }

    public String getFilename() {
        return filename;
    }

    public Path getFilePath() {
        return filePath;
    }

    public long getMtimeMs() {
        return mtimeMs;
    }

    public String getDescription() {
        return description;
    }

    public String getType() {
        return type;
    }
}
