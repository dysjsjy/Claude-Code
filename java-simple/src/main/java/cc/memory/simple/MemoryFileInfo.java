package cc.memory.simple;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class MemoryFileInfo {
    private final Path path;
    private final MemoryType type;
    private final String content;
    private final Path parent;
    private final List<String> globs;
    private final boolean contentDiffersFromDisk;
    private final String rawContent;

    public MemoryFileInfo(
            Path path,
            MemoryType type,
            String content,
            Path parent,
            List<String> globs,
            boolean contentDiffersFromDisk,
            String rawContent) {
        this.path = path;
        this.type = type;
        this.content = content == null ? "" : content;
        this.parent = parent;
        this.globs = globs == null ? Collections.emptyList() : Collections.unmodifiableList(new ArrayList<>(globs));
        this.contentDiffersFromDisk = contentDiffersFromDisk;
        this.rawContent = rawContent;
    }

    public Path getPath() {
        return path;
    }

    public MemoryType getType() {
        return type;
    }

    public String getContent() {
        return content;
    }

    public Path getParent() {
        return parent;
    }

    public List<String> getGlobs() {
        return globs;
    }

    public boolean isContentDiffersFromDisk() {
        return contentDiffersFromDisk;
    }

    public String getRawContent() {
        return rawContent;
    }

    @Override
    public String toString() {
        return "MemoryFileInfo{" +
                "path=" + path +
                ", type=" + type +
                ", contentLength=" + content.length() +
                ", parent=" + parent +
                ", globs=" + globs +
                ", contentDiffersFromDisk=" + contentDiffersFromDisk +
                '}';
    }
}
