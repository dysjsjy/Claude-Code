# CC Memory 实现学习路线

这份路线面向源码学习和调试。这里的 `memory` 不是一个单一模块，而是几套机制叠在一起：

- `CLAUDE.md` 指令记忆：启动和上下文构建时自动读取，影响模型行为。
- auto memory / memdir：持久化到 memory 目录，`MEMORY.md` 作为索引，具体记忆拆到多个 `.md` 文件。
- agent memory：给 subagent 单独配置的持久记忆。
- session memory：当前会话内用于摘要、压缩和恢复上下文的记忆，不等同于跨会话 auto memory。
- team memory：feature gate 下的共享团队记忆，可先了解主线后再看。

建议学习顺序是：先把 `CLAUDE.md` 注入链路和 auto memory 主链路跑通，再看后台抽取、相关记忆召回，最后看 agent memory 和 session memory。

## 1. 先建立心智模型

先记住两条主线：

1. 启动/每轮请求前，把已有记忆加载进模型上下文。
2. 每轮结束后，可能由主 agent 或后台 forked agent 把新信息写回 memory 文件。

最核心入口：

- `src/constants/prompts.ts`：系统 prompt 中调用 `loadMemoryPrompt()`，告诉模型如何使用 auto memory。
- `src/context.ts`：`getUserContext()` 调用 `getMemoryFiles()` 和 `getClaudeMds()`，把 `CLAUDE.md`、rules、auto memory 索引等转成用户上下文。
- `src/utils/claudemd.ts`：发现、读取、预处理、格式化各种 memory 文件。
- `src/memdir/paths.ts`：判断 auto memory 是否启用，以及 memory 目录路径如何计算。
- `src/memdir/memdir.ts`：构造 auto memory 行为说明，处理 `MEMORY.md` 截断。
- `src/services/extractMemories/extractMemories.ts`：每轮结束后的后台记忆抽取。

## 2. 第一阶段：CLAUDE.md 注入链路

目标：理解“哪些文件会被读入上下文、顺序是什么、内容如何变形”。

重点文件：

- `src/context.ts`
  - `getUserContext()` 是用户上下文入口。
  - 它会跳过 `CLAUDE_CODE_DISABLE_CLAUDE_MDS` 和 bare mode 的情况。
  - 正常路径是 `getMemoryFiles()` -> `filterInjectedMemoryFiles()` -> `getClaudeMds()`。
- `src/utils/claudemd.ts`
  - `processMemoryFile()` 读取单个文件，并处理 frontmatter、HTML 注释、`@include`。
  - `processMdRules()` 读取 `.claude/rules/*.md`。
  - `getMemoryFiles()` 汇总 managed/user/project/local/auto/team memory。
  - `getClaudeMds()` 把文件列表格式化成模型看到的 `claudeMd` 内容。

建议按这个顺序 debug：

1. 在 `src/context.ts:getUserContext()` 打断点，看 `shouldDisableClaudeMd` 和 `claudeMd`。
2. 进入 `src/utils/claudemd.ts:getMemoryFiles()`，观察最终返回的 `MemoryFileInfo[]`。
3. 进入 `processMemoryFile()`，看一个 `CLAUDE.md` 如何被解析。
4. 进入 `getClaudeMds()`，看 type description 和最终拼接文本。

需要特别关注：

- 文件加载优先级：managed -> user -> project -> local，后加载的优先级更高。
- project memory 会从当前目录一路向上找 `CLAUDE.md`、`.claude/CLAUDE.md`、`.claude/rules/*.md`。
- `@include` 会把被 include 文件作为独立 entry 放到 include 发起文件之前。
- frontmatter 的 `paths` 会影响 conditional rules。
- `AutoMem` 和 `TeamMem` 的 `MEMORY.md` 会经过 `truncateEntrypointContent()`。

## 3. 第二阶段：auto memory 路径和 prompt

目标：理解 auto memory 的目录怎么确定，以及模型为什么知道要读写这些文件。

重点文件：

- `src/memdir/paths.ts`
  - `isAutoMemoryEnabled()`：auto memory 总开关。
  - `getMemoryBaseDir()`：默认使用 Claude config home，也支持 remote memory dir。
  - `getAutoMemPath()`：最终目录，通常是 `<config>/projects/<sanitized-git-root>/memory/`。
  - `getAutoMemEntrypoint()`：`MEMORY.md` 路径。
  - `isAutoMemPath()`：权限和后台抽取都会用它判断路径是否属于 auto memory。
- `src/memdir/memdir.ts`
  - `loadMemoryPrompt()`：系统 prompt 中的 memory 段。
  - `buildMemoryLines()`：告诉模型怎样保存记忆。
  - `buildMemoryPrompt()`：agent memory 会用，包含 `MEMORY.md` 内容。
  - `truncateEntrypointContent()`：限制 `MEMORY.md` 索引长度和大小。

建议先看这些开关：

- `CLAUDE_CODE_DISABLE_AUTO_MEMORY=true` 会关闭 auto memory。
- `CLAUDE_CODE_SIMPLE` / bare mode 会关闭 auto memory 的后台部分。
- remote 模式如果没有 `CLAUDE_CODE_REMOTE_MEMORY_DIR`，会关闭 auto memory。
- settings 里的 `autoMemoryEnabled` 可以关闭。
- `CLAUDE_COWORK_MEMORY_PATH_OVERRIDE` 可以直接指定 auto memory 目录，适合 debug 隔离。

PowerShell 调试时可以用临时目录隔离：

```powershell
$env:CLAUDE_COWORK_MEMORY_PATH_OVERRIDE='D:\tmp\cc-memory-debug\memory\'
bun run dev
```

## 4. 第三阶段：相关记忆召回

目标：理解为什么有些具体 memory 文件会在用户提问时被额外拉进上下文。

重点文件：

- `src/memdir/memoryScan.ts`
  - `scanMemoryFiles()` 递归扫描 memory 目录下的 `.md` 文件。
  - 跳过 `MEMORY.md`，因为它是索引。
  - 只读取前若干行 frontmatter，拿 `description` 和 `type`。
  - `formatMemoryManifest()` 把扫描结果变成 selector prompt 的候选列表。
- `src/memdir/findRelevantMemories.ts`
  - `findRelevantMemories()` 扫描候选，然后调用 `sideQuery()` 让模型选择最多 5 个相关记忆。
- `src/utils/attachments.ts`
  - `startRelevantMemoryPrefetch()` 在 query 早期启动预取。
  - `getRelevantMemoryAttachments()` 把选中的 memory 文件变成 attachment。
- `src/query.ts`
  - 查询开始附近会调用 `startRelevantMemoryPrefetch()`。

这条链路依赖 feature gate，例如 `tengu_moth_copse`。如果 gate 关闭，主路径仍然可以通过 `MEMORY.md` 索引看到 auto memory，但不会走“相关文件预取”。

## 5. 第四阶段：记忆写入和后台抽取

目标：理解新记忆何时写入、谁写入、为什么不会无限乱写。

重点文件：

- `src/utils/backgroundHousekeeping.ts`
  - `startBackgroundHousekeeping()` 中初始化 `initExtractMemories()`。
- `src/query/stopHooks.ts`
  - `handleStopHooks()` 在一轮模型回复结束后触发后台任务。
  - 满足 gate 时调用 `executeExtractMemories()`。
- `src/services/extractMemories/extractMemories.ts`
  - `initExtractMemories()` 初始化闭包状态。
  - `executeExtractMemories()` 是公开入口。
  - `runExtraction()` 构造 forked agent prompt 并执行抽取。
  - `hasMemoryWritesSince()` 如果主 agent 已经写了 auto memory，就跳过后台抽取。
  - `createAutoMemCanUseTool()` 限制后台 agent 只能读、搜，以及写 auto memory 目录。
- `src/services/extractMemories/prompts.ts`
  - 后台抽取 agent 实际收到的保存规则。

关键机制：

- 后台抽取不是主 agent 直接继续工作，而是 `runForkedAgent()`。
- 它使用 `lastMemoryMessageUuid` 做游标，只处理上次之后的新消息。
- 如果抽取正在进行，后续触发会 coalesce，只保留最新上下文做 trailing run。
- 写权限被限制到 `isAutoMemPath(file_path)`，避免后台 agent 写到任意位置。
- 抽取完成后会把非 `MEMORY.md` 的写入路径转成 `memory_saved` 系统消息。

## 6. 第五阶段：/memory 命令和 UI

目标：理解用户手动查看/编辑 memory 的入口。

重点文件：

- `src/commands/memory/index.ts`
- `src/commands/memory/memory.tsx`
- `src/components/memory/MemoryFileSelector.tsx`
- `src/components/memory/MemoryUpdateNotification.tsx`

`/memory` 做的事情比较直接：

1. 清理并预热 `getMemoryFiles()` 缓存。
2. 展示可编辑的 memory 文件列表。
3. 用户选择文件后，必要时创建文件，再用 `$VISUAL` 或 `$EDITOR` 打开。

这里适合看 UI 和文件发现结果是否一致，不是 auto memory 写入算法的核心。

## 7. 第六阶段：agent memory

目标：理解 subagent 为什么可以有自己的独立 memory。

重点文件：

- `src/tools/AgentTool/agentMemory.ts`
  - `AgentMemoryScope = 'user' | 'project' | 'local'`。
  - `getAgentMemoryDir()` 根据 scope 计算目录。
  - `getAgentMemoryEntrypoint()` 固定返回 `MEMORY.md`。
  - `loadAgentMemoryPrompt()` 复用 `buildMemoryPrompt()` 构造 agent 专属 prompt。
- `src/tools/AgentTool/loadAgentsDir.ts`
  - 解析 agent frontmatter 里的 `memory` 字段。
  - memory 启用时注入 Read/Edit/Write 工具访问 memory。
  - 给 agent system prompt 追加 `loadAgentMemoryPrompt()`。
- `src/tools/AgentTool/agentMemorySnapshot.ts`
  - 处理 agent memory snapshot 初始化和同步状态。

agent memory 和主 auto memory 的共同点是文件结构和 prompt 规则类似；区别是目录按 agent type 和 scope 隔离。

## 8. 第七阶段：session memory

目标：不要把 session memory 和 auto memory 混淆。session memory 更像“当前会话摘要文件”，主要服务 compaction。

重点文件：

- `src/services/SessionMemory/sessionMemory.ts`
  - `initSessionMemory()` 注册 post-sampling hook。
  - `extractSessionMemory()` 到阈值后更新 session memory。
  - `manuallyExtractSessionMemory()` 手动触发。
- `src/services/SessionMemory/sessionMemoryUtils.ts`
  - 保存 `lastSummarizedMessageId`、初始化状态和阈值配置。
  - `getSessionMemoryContent()` 读取当前 session memory 文件。
- `src/services/SessionMemory/prompts.ts`
  - session memory 模板、更新 prompt、空模板判断、compact 前截断。
- `src/services/compact/sessionMemoryCompact.ts`
  - `trySessionMemoryCompaction()` 优先尝试用 session memory 做 compact。
  - `calculateMessagesToKeepIndex()` 决定 compact 后保留哪些消息。
- `src/services/compact/autoCompact.ts`
  - auto compact 时尝试 session memory compaction。

关键区别：

- auto memory 是跨会话持久记忆。
- session memory 是当前 transcript 的工作摘要。
- auto memory 目录来自 `getAutoMemPath()`。
- session memory 路径来自 `getSessionMemoryPath()`。

## 9. 单独 test/debug 路线

这个仓库根目录目前没有一等 `test` 脚本，所以建议先写“可调试 smoke 脚本”或靠近模块的小测试文件。目标是把纯逻辑先测清楚，少依赖真实 API。

优先测试这些低依赖函数：

1. `src/memdir/memdir.ts:truncateEntrypointContent()`
   - 输入超过 200 行，断言有截断 warning。
   - 输入单行超大内容，断言 byte cap 生效。
2. `src/memdir/memoryScan.ts:scanMemoryFiles()`
   - 在 `D:\tmp` 建临时 memory 目录。
   - 放入 `MEMORY.md`、带 frontmatter 的 topic `.md`、非 `.md` 文件。
   - 断言跳过 `MEMORY.md`，读取 `description` 和 `type`。
3. `src/utils/claudemd.ts:processMemoryFile()`
   - 测 frontmatter stripping。
   - 测 `@include` 顺序。
   - 测 HTML comment stripping。
   - 测循环 include 不会无限递归。
4. `src/utils/claudemd.ts:getClaudeMds()`
   - 手工构造 `MemoryFileInfo[]`，断言不同 type 的描述和拼接顺序。
5. `src/services/extractMemories/extractMemories.ts:createAutoMemCanUseTool()`
   - Read/Grep/Glob 应允许。
   - Write/Edit 到 auto memory 目录应允许。
   - Write/Edit 到其他目录应拒绝。

建议的 smoke 脚本结构：

```ts
import { mkdtemp, writeFile, rm } from 'fs/promises'
import { join } from 'path'
import { tmpdir } from 'os'
import { scanMemoryFiles } from '../src/memdir/memoryScan.js'

const dir = await mkdtemp(join(tmpdir(), 'cc-memory-'))
try {
  await writeFile(join(dir, 'MEMORY.md'), '- index only\n')
  await writeFile(
    join(dir, 'debug.md'),
    '---\ndescription: Debug preference\ntype: user\n---\nUse focused tests.\n',
  )

  const files = await scanMemoryFiles(dir, new AbortController().signal)
  console.log(files)
} finally {
  await rm(dir, { recursive: true, force: true })
}
```

调试命令示例：

```powershell
bun --inspect-brk .\path\to\memory-smoke.ts
```

如果要调 `getMemoryFiles()`，建议用 `CLAUDE_COWORK_MEMORY_PATH_OVERRIDE` 把 auto memory 目录导向 `D:\tmp`，并在脚本开头清掉 memoize cache：

```ts
import { clearMemoryFileCaches } from '../src/utils/claudemd.js'
import { getAutoMemPath } from '../src/memdir/paths.js'

process.env.CLAUDE_COWORK_MEMORY_PATH_OVERRIDE = 'D:\\tmp\\cc-memory-debug\\memory\\'
getAutoMemPath.cache?.clear?.()
clearMemoryFileCaches()
```

## 10. 全链路调试路线

目标：从 CLI 启动到模型看到 memory，再到一轮结束后写回 memory。

准备：

```powershell
$env:CLAUDE_COWORK_MEMORY_PATH_OVERRIDE='D:\tmp\cc-memory-debug\memory\'
bun run dev
```

建议断点顺序：

1. `src/constants/prompts.ts`
   - 断在 `loadMemoryPrompt()` 被系统 prompt 调用的位置。
   - 看 auto memory prompt 是否被加入。
2. `src/context.ts:getUserContext()`
   - 看 `claudeMd` 最终是否包含 `CLAUDE.md` 和 auto memory `MEMORY.md`。
3. `src/utils/claudemd.ts:getMemoryFiles()`
   - 看 discovered files 的 type、path、content。
4. `src/query.ts`
   - 看 `startRelevantMemoryPrefetch()` 是否启动。
5. `src/utils/attachments.ts`
   - 看相关 memory 是否被选择成 attachment。
6. `src/query/stopHooks.ts:handleStopHooks()`
   - 一轮结束后，看是否进入 `executeExtractMemories()`。
7. `src/services/extractMemories/extractMemories.ts:runExtraction()`
   - 看 `newMessageCount`、`memoryDir`、`existingMemories`、`userPrompt`。
   - 看 `runForkedAgent()` 返回的 `writtenPaths`。
8. `src/utils/permissions/filesystem.ts`
   - 如果写入被拒，查 auto memory path 权限判断。
9. `src/cli/print.ts`
   - 非交互或退出时会 drain pending extraction，避免后台抽取还没结束进程就退出。

交互式验证方式：

1. 先在 `D:\tmp\cc-memory-debug\memory\MEMORY.md` 手动放一条索引。
2. 启动 `bun run dev`。
3. 问一个能命中索引的简单问题，观察 `claudeMd` 或 relevant attachment。
4. 再对 CLI 说“请记住：我调试 cc memory 时优先写单文件 smoke test”。
5. 一轮结束后检查 `D:\tmp\cc-memory-debug\memory\` 是否新增 topic 文件或更新 `MEMORY.md`。

如果没有 API key 或不想真实调用模型，就只做前半段：`loadMemoryPrompt()`、`getUserContext()`、`getMemoryFiles()`、`getClaudeMds()`。后台抽取和 relevant selector 都会依赖模型调用。

## 11. 推荐最终掌握顺序

按下面顺序看源码最省力：

1. `src/context.ts`
2. `src/utils/claudemd.ts`
3. `src/memdir/paths.ts`
4. `src/memdir/memdir.ts`
5. `src/memdir/memoryScan.ts`
6. `src/memdir/findRelevantMemories.ts`
7. `src/utils/attachments.ts`
8. `src/query.ts`
9. `src/query/stopHooks.ts`
10. `src/services/extractMemories/extractMemories.ts`
11. `src/tools/AgentTool/agentMemory.ts`
12. `src/tools/AgentTool/loadAgentsDir.ts`
13. `src/services/SessionMemory/sessionMemory.ts`
14. `src/services/compact/sessionMemoryCompact.ts`

完成这条路线后，你应该能回答四个问题：

- 一个 `CLAUDE.md` 或 `.claude/rules/*.md` 为什么会进入上下文？
- auto memory 的 `MEMORY.md` 和 topic 文件分别承担什么角色？
- 一轮对话结束后，什么条件下会触发后台记忆抽取？
- session memory 为什么服务 compaction，而不是普通跨会话记忆？
