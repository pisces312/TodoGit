# AGENTS.md

本文件是 AI 代理在本仓库工作时的入口（原 `CLAUDE.md` 已并入）。
**这里只放入口和硬规则；具体做法见下方索引，不要只读这里就动手。**

## 仓库

`pisces312/TodoGit` —— 已独立化为 **TodoGit**（原 Tasks.org fork，上游 `tasks/tasks`）。
fork 定制：Git 同步（JGit + mwiede jsch）、设置导出/导入、debug 红图标与 `.debug` 包名、
ABI splits、环境变量签名。**2026-11-21 决策：不再接收上游修改，改为独立项目、问题用 AI 自修复**。
**2026-12-26 精简决策：应用只专注 Android + Git 同步**——已物理删除 CalDAV / Google / Etebase /
Microsoft 账号与同步体系、OpenTasks、Stripe 订阅、`composeApp` 与 `cert4android` 模块及 `jvm` target；
仅保留本地清单（底层复用 `CaldavAccount` 表 `TYPE_LOCAL` 行，避免 Room 迁移破坏老用户数据）和 Git 同步。
构建和测试在本机运行。正式版通过 `./build.sh` 生成签名 APK，再随对应 Git 标签发布到 GitHub Releases。

**私有文档目录**：本项目设计/方案/调研等私有文档统一存放 `D:\workspace\design\TodoGit\`
（与其他项目一致，按项目名建目录），不放进本仓库。

## 常用命令

```bash
./build.sh                                          # 正式版：TodoGit-generic-arm64-v8a-release.apk（release generic arm64-v8a）
./gradlew :app:compileGenericDebugKotlin -PbuildAbi=arm64-v8a   # 编译校验（快）
./gradlew :app:testGenericDebugUnitTest             # 单元测试
./gradlew :app:lintGenericDebug -PbuildAbi=arm64-v8a   # Lint（app/lint.xml）
```

`build.sh` 在 Windows 上必须用 Git Bash（`D:\dev\git\bin\bash.exe`），不能用 WSL 的 bash。
完整命令、签名、JDK、ABI、模拟器跑仪器测试见 [`docs/build-and-environment.md`](docs/build-and-environment.md)。

**模拟器直接装 arm64 包，不要为模拟器另建 x86_64**：本机 AVD（`pixel6`）虽是
`abi.type=x86_64`（android-34 google_apis），但 API 30+ 镜像自带 ARM 转译，
`adb install app/build/outputs/apk/generic/debug/TodoGit-generic-arm64-v8a-debug.apk` 可直接运行。
这样上机验证的就是交付用的同一份产物，不必多跑一次构建。

## 硬规则

1. **只 commit，不 push**；push 需用户显式确认。
2. 破坏性操作（删除分支、`reset --hard`、批量改文件）先说明再执行。
3. 正式版只构建 `generic` + `arm64-v8a`（`./build.sh` 默认），不要构建其它 flavor / ABI。
4. **不再合并上游**（2026-11-21 决策）：不执行 `git merge upstream/main`，问题在本仓库用 AI 定位修复。
   历史合并约定见 [`docs/upstream-merge-conventions.md`](docs/upstream-merge-conventions.md)，仅作归档。
5. 禁止把密钥、口令、keystore 内容写入仓库。
6. debug 包名的两处契约（kmp 的 `APPLICATION_ID` 带 `.debug`、debug 红图标）
   丢一处就会让 Content Provider API 静默失效或无法区分正式包，
   见 [`docs/architecture.md`](docs/architecture.md) 的"debug 变体的包名契约"一节。
7. 改 `AndroidManifest.xml` 删除 provider 节点时只能逐个精确删目标 `<provider>`，**严禁按连续
   `<provider>` 段批量删**：`InitializationProvider`（含禁 `WorkManagerInitializer` 自启的 meta-data）、
   `FileProvider`、三个任务 ContentProvider 紧挨着 OpenTasks provider，误删会导致 lint 失败或功能失效。
8. **Git 同步工作区与格式纪律**（详见 [`docs/git-sync-design.md`](docs/git-sync-design.md) 和
   `D:\workspace\design\TodoGit\git-sync-v2-plan.md` 第 7 节）：
   - 本地增删改只通过 `GitWorkingTreeMirror` 增量写工作区文件，**禁止自动触发 Git commit/pull/push**；
     只有用户显式触发同步（`GitSyncWorker`）才走「先 commit 本地 → merge → 按 tree diff 回写 DB → push」。
   - 常规同步**禁止**调 `GitJsonExporter.exportTo`（它会清空重建目录）或 `reset --hard` 冲掉未提交工作区；
     工作区删除只限镜像账本记录过且已从 DB 物理删除的 UUID 文件。**唯一例外**是用户在设置页显式点击
     「重建工作区并同步」（`rebuildWorkspaceAndSync`）：持锁在目标分支上清掉非隐藏导出文件后从 DB 全量重导出，
     再走正常 commit/merge/push（保留 `.git` 历史与 Room DB，不 force push）。
   - `GitRepoLock` 不可重入：`syncToGit`/`rebuildWorkspaceAndSync`/`resolveConflicts`/`flushNow` 包装锁内只能调对应
     `*Locked`/`*UnderLock` 方法（如 `rebuildWorkspaceUnderLock`/`flushUnderLock(repoDir)`）。
   - **UUID 关联与终身不变铁律**：任务 UUID 即 `tasks.remoteId`，创建时分配；`TaskDao.update` 和
     `updateInternal(List)` 必须将已有有效 `remoteId` 钉住为 DB 现值（即使调用方传入新 UUID 也不许改），
     仅对 DB 现值为空/`"0"` 的历史行自愈。同步到另一台设备必须把该 UUID 原样写进对方 DB `tasks.remoteId`
     （导入以文件名 UUID/`remoteId` 为准，只按 UUID 查找；新 UUID 一律直接作为新任务创建），**绝不按 title/名称
     关联任务**；标签也按 UUID 关联——`tagUid` = `TagData.remoteId`，标签名只是显示字段。
   - **单任务 JSON 自包含与字节收敛**：任务 JSON 用 `encodeDefaults = true` 显式写出全部 `Task` 字段，并内嵌
     `listUuid`/`parentUuid`/`alarms`/`geofences`/`places`/`tags`/`tagDefinitions`/`comments`/`attachments`/
     `attachmentFiles`（设备私有 `caldavTasks`/`vtodo`/本机 `_id` 不导出）。必须满足 `export(import(x)) == x`：
     导入用 `taskDao.update(..., updateTimestamp = false)`（新行直接 `taskDao.insert` 保留远端 `creationDate`），
     `parentUuid`/`listUuid` 为 null 时清空对应关联而非保留旧值或回退默认清单，墓碑按全量 `task` 字段覆盖。
   - Kotlin 块注释支持嵌套：KDoc/注释里**严禁出现 `/*` 相邻字符**（例如 `` `meta/*.json` `` 的 `/*` 会开启内层注释
     把后半文件吞掉，报 `Missing '}'` 和 EOF `Unclosed comment`）。

## 索引

| 主题 | 文档 |
|---|---|
| 模块、flavor、debug 包名契约、技术栈、**任务列表 UI 的接线（排查 UI 问题前必读）** | [`docs/architecture.md`](docs/architecture.md) |
| 构建命令、签名、JDK、ABI、本地跑仪器测试 | [`docs/build-and-environment.md`](docs/build-and-environment.md) |
| 模拟器上手动验证 UI（装包、驱动、录屏、帧级位移测量） | [`.qoder/skills/tasks-emulator-verify/SKILL.md`](.qoder/skills/tasks-emulator-verify/SKILL.md) |
| 多语言约定（只维护 en + zh-rCN） | [`docs/i18n.md`](docs/i18n.md) |
| **TodoGit 独立化方案（改名/改包名/脱钩）** | `D:\workspace\design\TodoGit\todogit-independent-plan.md`（仓库外，已执行 2026-11-21） |
| 合并上游（历史归档，不再适用） | [`docs/upstream-merge-conventions.md`](docs/upstream-merge-conventions.md) |
| 最近一次合并记录（历史） | [`docs/upstream-sync-2026-11-11.md`](docs/upstream-sync-2026-11-11.md) |
| Git 同步设计（含增量镜像与防乒乓规范） | [`docs/git-sync-design.md`](docs/git-sync-design.md) |
| **Git 同步 v2 方案（下拉刷新接线/一任务一文件/冲突处理/历史压缩）** | `D:\workspace\design\TodoGit\git-sync-v2-plan.md`（仓库外，2026-12-26） |
| 设置导入导出设计 | [`docs/settings-export-import-design.md`](docs/settings-export-import-design.md) |
| 标题原地编辑 / 子任务标题原地编辑 | [`docs/inline-task-title-editing-design.md`](docs/inline-task-title-editing-design.md) |
| 列表页快捷添加子任务入口 | [`docs/subtask-quick-add-design.md`](docs/subtask-quick-add-design.md) |
