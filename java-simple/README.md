# Java Simple CC Memory

这是一个用标准 Java 写的简化版 Claude Code memory 实现，目的是先用较少代码理解主链路，再回头看 `src/` 里的真实 TypeScript 源码。

它刻意保留了 cc 源码里的核心方法名：

- `Memdir.loadMemoryPrompt()`
- `Memdir.truncateEntrypointContent()`
- `Paths.getAutoMemPath()`
- `Paths.getAutoMemEntrypoint()`
- `Paths.isAutoMemoryEnabled()`
- `ClaudeMd.getMemoryFiles()`
- `ClaudeMd.filterInjectedMemoryFiles()`
- `ClaudeMd.getClaudeMds()`
- `MemoryScan.scanMemoryFiles()`
- `FindRelevantMemories.findRelevantMemories()`
- `ExtractMemories.executeExtractMemories()`

简化点：

- 不调用真实模型。`FindRelevantMemories` 用关键词打分替代 `sideQuery()`。
- 后台抽取不用 forked agent。`ExtractMemories` 只识别 `remember:` / `请记住` 这类文本并写入 memory 文件。
- 只实现 auto memory 和 CLAUDE.md 主链路。team memory、复杂 settings、hook、权限系统只用注释和简化逻辑表达。

## 编译运行

在仓库根目录执行：

```powershell
javac -encoding UTF-8 -d java-simple\out (Get-ChildItem -Recurse java-simple\src\main\java\*.java).FullName
java -cp java-simple\out cc.memory.simple.MemoryDemo
```

运行后会在 `java-simple/demo-work/` 下生成演示用的 `CLAUDE.md`，并在 `java-simple/demo-memory/` 下生成 auto memory 文件。

## 推荐调试顺序

1. `MemoryDemo.main()`
2. `Context.getUserContext()`
3. `ClaudeMd.getMemoryFiles()`
4. `ClaudeMd.processMemoryFile()`
5. `ClaudeMd.getClaudeMds()`
6. `Memdir.loadMemoryPrompt()`
7. `FindRelevantMemories.findRelevantMemories()`
8. `ExtractMemories.executeExtractMemories()`

这样对应 cc 真实源码里的主线：

```text
prompts.ts/loadMemoryPrompt
context.ts/getUserContext
utils/claudemd.ts/getMemoryFiles/getClaudeMds
memdir/paths.ts/getAutoMemPath
memdir/memdir.ts/buildMemoryLines/truncateEntrypointContent
memdir/memoryScan.ts/scanMemoryFiles
memdir/findRelevantMemories.ts/findRelevantMemories
services/extractMemories/extractMemories.ts/executeExtractMemories
```
