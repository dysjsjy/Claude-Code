package cc.memory.simple;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Context {
    private Context() {
    }

    public static Map<String, String> getUserContext() {
        boolean shouldDisableClaudeMd = Paths.isEnvTruthy(System.getenv("CLAUDE_CODE_DISABLE_CLAUDE_MDS"));
        String claudeMd = "";
        if (!shouldDisableClaudeMd) {
            List<MemoryFileInfo> files = ClaudeMd.filterInjectedMemoryFiles(ClaudeMd.getMemoryFiles());
            claudeMd = ClaudeMd.getClaudeMds(files);
        }

        Map<String, String> context = new LinkedHashMap<>();
        if (!claudeMd.isBlank()) {
            context.put("claudeMd", claudeMd);
        }
        context.put("currentDate", "Today's date is " + LocalDate.now() + ".");
        return context;
    }
}
