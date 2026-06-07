package cc.memory.simple;

public final class EntrypointTruncation {
    private final String content;
    private final int lineCount;
    private final int byteCount;
    private final boolean wasLineTruncated;
    private final boolean wasByteTruncated;

    public EntrypointTruncation(
            String content,
            int lineCount,
            int byteCount,
            boolean wasLineTruncated,
            boolean wasByteTruncated) {
        this.content = content;
        this.lineCount = lineCount;
        this.byteCount = byteCount;
        this.wasLineTruncated = wasLineTruncated;
        this.wasByteTruncated = wasByteTruncated;
    }

    public String getContent() {
        return content;
    }

    public int getLineCount() {
        return lineCount;
    }

    public int getByteCount() {
        return byteCount;
    }

    public boolean wasLineTruncated() {
        return wasLineTruncated;
    }

    public boolean wasByteTruncated() {
        return wasByteTruncated;
    }
}
