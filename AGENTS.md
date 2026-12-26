# AGENTS.md

本文件是 AI 代理在本仓库工作时的入口（原 `CLAUDE.md` 已并入）。
**这里只放入口和硬规则；具体做法见下方索引，不要只读这里就动手。**

## 仓库

`pisces312/TodoGit` —— 已独立化为 **TodoGit**（原 Tasks.org fork，上游 `tasks/tasks`）。
fork 定制：Git 同步（JGit + mwiede jsch，SSH）、设置导出/导入、标题原地编辑 + 行尾详情箭头、
子任务快捷添加与一键清理已完成子任务、清单级默认优先级、手机竖屏两段式双侧栏、
debug 红图标与 `.debug` 包名、ABI splits、环境变量签名。
**2026-11-21 决策：不再接收上游修改，改为独立项目、问题用 AI 自修复**。
**2026-12-26 精简决策：应用只专注 Android + 本地清单 + Git 同步**——已物理删除 CalDAV / Google / Etebase /
Microsoft 账号与同步体系、OpenTasks、Stripe 订阅、`composeApp` 与 `cert4android` 模块及 `jvm` target。

当前架构与产品形态要点：

- **Gradle 模块**：只有 `:app`、`:data`、`:kmp`、`:baselineprofile`（见 `settings.gradle.kts`）。
  前三个是应用本体模块（`app` 只依赖 `data` + `kmp`）；`:baselineprofile` 是 `android.test` 测试模块
  （自带 `store` flavor 维度），不参与 `./build.sh` 交付。交付变体只有 **`generic`**。
- **纯本地清单，底层仍叫 `Caldav*`**：清单复用 `CaldavCalendar`（表 `caldav_lists`，`TYPE_LOCAL` 行），
  任务-清单关联在 `caldav_tasks`（`cd_calendar` = `cdl_uuid`），避免 Room 迁移破坏老用户数据。
  读到 `Caldav*` 类名/表名时不要误以为还存有 CalDAV 网络同步逻辑。
- **设置页第一层结构**：第一个入口是 **Git 同步**（`SettingsDestination.GitSync` → `GitSync()`）；
  原「备份」已改名为 **本地备份 / Local backup**（`backup_BPr_header`，`Backups()`，只含本地 JSON 备份/导入、
  自动备份、设置导入导出），备份页内的 Git 同步卡片已移除；设置页顶部的「本地清单」账户卡片组也已删除
  （清单管理走侧栏底部「管理任务清单」进入清单设置）。`SettingsDestination.McpServer` 路由当前保留但点击不跳转。
- **版本与发布**：`version.properties` 维护 `VERSION_NAME` / `VERSION_CODE`（当前 `1.0.0` / `1000000`）。
  正式版通过 `./build.sh` 生成签名 APK；版本号升级、打标签、push、上传 GitHub Releases 都只在用户明确要求时执行。

**私有文档目录**：本项目设计/方案/调研等私有文档统一存放 `D:\workspace\design\TodoGit\`
（与其他项目一致，按项目名建目录），不放进本仓库。

## 常用命令

```bash
./build.sh                                          # 正式版：TodoGit-generic-arm64-v8a-release.apk（release generic arm64-v8a）
./build.sh debug                                    # 调试版：TodoGit-generic-arm64-v8a-debug.apk
./gradlew :app:compileGenericDebugKotlin -PbuildAbi=arm64-v8a   # 编译校验（快，不等于整包通过）
./gradlew :kmp:testDebugUnitTest :app:testGenericDebugUnitTest -PbuildAbi=arm64-v8a   # 单元测试（KMP + app）
./gradlew :app:lintGenericDebug -PbuildAbi=arm64-v8a   # Lint（app/lint.xml）
./gradlew :app:testGenericDebugUnitTest -PbuildAbi=arm64-v8a --tests "*.GitSyncManagerIntegrationTest"   # 单个测试类
```

- 改了共享代码、`SettingsDestination` 或 `kmp` 字符串时，单元测试要连 `:kmp:testDebugUnitTest` 一起跑。
  Git 同步集成测试 `GitSyncManagerIntegrationTest` 在 `app/src/test`，由 `:app:testGenericDebugUnitTest` 执行。
- `build.sh` 在 Windows 上必须用 Git Bash（`"D:\dev\git\bin\bash.exe" -lc "cd /d/3rd-party-projects/todogit && ./build.sh"`），
  不能用 WSL 的 bash（`C:\Windows\System32\bash.exe`）。
- Gradle 用 JDK 25（`D:\dev\jdk-25`）；单独跑 `apksigner.bat` 等 SDK 工具时若临时 shell 无 `JAVA_HOME`，
  可指向 `D:\dev\AndroidStudio\jbr`（`apksigner` / `aapt` 用 `build-tools/36.0.0` 下的 `.bat` / `.exe`）。
- 完整命令、签名环境变量、JDK、ABI、`resConfigs` 说明见 [`docs/build-and-environment.md`](docs/build-and-environment.md)。

**模拟器验证分两种场景，参数不要混用**：

- **手动装包验证 UI**：直接装 arm64 包（如
  `adb install app/build/outputs/apk/generic/debug/TodoGit-generic-arm64-v8a-debug.apk`）。
  本机 AVD（`pixel6`）虽是 `x86_64`（android-34 google_apis），但 API 30+ 镜像自带 ARM 转译可直接运行。
  这样上机验证的就是交付架构的同一份产物，不必另建 x86_64 包。
- **跑仪器测试（`connectedGenericDebugAndroidTest`）**：**不要带 `-PbuildAbi=arm64-v8a`**——ARM 转译下
  Mockito inline mock maker 无法 attach JVMTI，会让 `InjectingTestCase` 子类集体假失败（NPE on MockMaker）。
  具体约束与 `-class` 只跑首类的坑见 [`docs/build-and-environment.md`](docs/build-and-environment.md)「本地跑仪器测试」。

## 硬规则

1. **只 commit，不 push**；push、打/推 tag、创建 GitHub Release 需用户显式确认。**不要顺手改 `version.properties`**。
2. 破坏性操作（删除分支、`reset --hard`、批量改文件）先说明再执行。
3. 正式版只构建 `generic` + `arm64-v8a`（`./build.sh` 默认），不要构建其它 flavor / ABI。
4. **不再合并上游**（2026-11-21 决策）：不执行 `git merge upstream/main`，问题在本仓库用 AI 定位修复。
   历史合并约定见 [`docs/upstream-merge-conventions.md`](docs/upstream-merge-conventions.md)，仅作归档。
5. 禁止把密钥、口令、keystore 内容写入仓库。
6. **debug 包名的两处契约**（`opentasks_authority` 契约已随 OpenTasks 于 2026-12-26 移除，现只剩这两处）：
   1. `kmp/build.gradle.kts` 的 debug `buildConfigField("String", "APPLICATION_ID", ...)` 带 `.debug`；
   2. `app/src/debug/AndroidManifest.xml` 的红图标 `@mipmap/ic_launcher_red`（含 `activity-alias` 的 `tools:replace`）。
   丢一处就会让 Content Provider API 静默失效或无法区分正式包，见 [`docs/architecture.md`](docs/architecture.md)。
7. **改 `AndroidManifest.xml` 删除 `<provider>` 节点只能逐个精确删目标节点，严禁按连续 `<provider>` 段批量删**。
   OpenTasks provider 已删；当前该段依次包含 `InitializationProvider`（内含移除 `WorkManagerInitializer` 自启的
   meta-data）、`Astrid2TaskProvider`（`tasksprovider`）、`TasksContentProvider`（`${applicationId}`）、
   `TasksApiHiltProvider`（`${applicationId}.api`）、`FileProvider`、`WidgetIconProvider`。误删 meta-data
   或任务 ContentProvider 会导致 lint 失败、Provider API 或 WorkManager 初始化异常。
8. **多语言与双 README 同步**（详见 [`docs/i18n.md`](docs/i18n.md)）：
   - 只维护英文（`values`）与简体中文（`values-zh-rCN`）。新增 `values-xx` 目录必须同步 `app/build.gradle.kts`
     的 `resConfigs`（AGP 精确匹配区域标签，写 `"zh"` 不会带上 `zh-rCN`）。
   - 仓库有 **两套字符串资源**：App `R.string`（`app/src/main/res/values*`）与 KMP `Res.string`
     （`kmp/src/commonMain/composeResources/values*`，`todogit.kmp.generated.resources.Res`）。代码用哪套
     就在对应的 XML 加 key（例如设置第一层与 `GitSync` 页走 `Res.string`，`BackupsScreen` 多数文案走 `R.string`）；
     漏加 KMP 中文或错用 App `R.string` 会让中文界面显示英文。删除无用字符串时也要先全局搜清引用。
   - 改 `README.md` 时同步更新 `README.zh-CN.md`（反之亦然）。
9. **UI / 设置路由接线契约**：
   - 手机任务列表是 **View 体系**（`TaskListFragment` + RecyclerView + `TaskViewHolder` + `task_adapter_row.xml`），
     详情页是 `TaskEditFragment`，外层由 Compose `HomeScreen` 承载。改任务行 UI 先读 `docs/architecture.md` 的接线表，
     不要误改未挂载的 Compose 列表。
   - `SettingsDestination` 是 `@CommonParcelize` sealed class。新增设置子页时同步改三处：
     `SettingsDestination` 声明、`MainSettingsComposeFragment.navigateToSettings` 的 `when` 分支、
     `kmp/src/androidUnitTest/.../SettingsPaneParcelTest.kt` 的往返测试用例。
   - 手机竖屏侧栏（宽 < 600dp）走 `PhoneTaskDrawer` 两段式：屏幕左/右边缘横滑只打开第一段快捷清单面板
     （`QuickLists`），只有点面板底部「管理任务清单」按钮才展开第二段完整抽屉（`Full`）；Full 态按返回键
     直接回任务列表（不再回 QuickLists）。面板内滑展开手势已移除，不要照旧手势文档加回。
10. **Git 同步工作区与格式纪律**（最新权威说明见 [`docs/git-sync-design.md`](docs/git-sync-design.md)，
    另见 `D:\workspace\design\TodoGit\git-sync-v2-plan.md` 第 7 节）：
    - **日常增删改只写工作区文件，不触发 commit / pull / push**：普通任务编辑经 Room `InvalidationTracker`
      （防抖 1.5s）→ `GitWorkingTreeMirror.flushNow()` 增量写 `tasks/<uuid>.json` 等文件（`writeIfChanged` +
      镜像账本只删“曾被本机镜像且已从 DB 物理删除”的文件），**未建立同步基线前不写入**。
    - **同步触发入口有三类，写代码时分清路径**（全程持 `GitRepoLock` 且暂停镜像）：
      1. 任务列表下拉刷新（`TaskListFragment.onRefresh`）→ `syncAdapters.sync(USER_INITIATED)`（1s 防抖）→
         `GitSyncWorker`（WorkManager 唯一队列 `APPEND_OR_REPLACE`，带网络约束）→ `gitSyncManager.syncToGit()`；
      2. 标签增删改、标签选择、侧栏自定义等元数据变更（`TagSettingsViewModel` / `DrawerViewModel` 等调
         `syncAdapters.sync(METADATA_CHANGE)`）：**在 Git 同步已启用时也会经 `GitSyncWorker` 后台同步**（不弹用户结果日志），
         不要以为 `METADATA_CHANGE` 只写本地；
      3. **设置 → Git 同步**页点「立即同步 / 重建工作区」→ `GitSyncViewModel` 直接调
         `gitSyncManager.syncToGit(onStep)` / `rebuildWorkspaceAndSync(onStep)`（在 ViewModel 协程内带步骤日志执行，
         不经 WorkManager）。冲突选择走 `resolveConflicts` 等 `GitSyncManager` 方法。
    - **常规同步禁止全量清目录或硬重置**：禁止调 `GitJsonExporter.exportTo`（清空重建目录）或 `reset --hard`
      冲掉未提交工作区。**唯一例外**是用户显式点「重建工作区并同步」（`rebuildWorkspaceAndSync`）：持锁在目标分支上
      清掉非隐藏导出文件后从 DB 全量重导出，再走正常 commit/merge/push（保留 `.git` 历史与 Room DB，不 force push）。
    - **`GitRepoLock` 不可重入**：`syncToGit` / `rebuildWorkspaceAndSync` / `resolveConflicts` / `flushNow`
      等包装锁内只能调对应 `*Locked` / `*UnderLock` 方法（如 `syncToGitLocked` / `rebuildWorkspaceUnderLock` /
      `flushUnderLock(repoDir)`），严禁锁内再调外层加锁包装方法。
    - **合并回写原子性、Checkpoint 与并发编辑保护（2026-12-26 新增铁律）**：
      - 合并完成后从 `preMergeHead..HEAD` 的 tree diff 读差异；Room 表 `git_sync_checkpoint`（`GitSyncCheckpointDao`）
        记录当前分支和 `preMergeHead`，**应用 Room 差异与清除 checkpoint 必须在同一个 Room 事务内完成**，
        下次同步/启动先恢复未完成的待回写批次，禁止拆事务造成“半批导入”。
      - **首次对账**：分支尚无基线时，先把远端原始提交树与 Room 按 UUID 对账（只在远端→导入、只在本地→保留待镜像、
        同 UUID 内容不同→存两份快照进冲突页），首次对账完成前禁止先把本地任务镜像覆盖到工作区。
      - **并发编辑保护**：回写事务比较当前 Room、合并前快照和合并结果；若同步期间本地又编辑了同一 UUID，
        **整批暂停回写**并交用户在 `GitConflictsActivity` 选择（保留本地 / 使用合并版本）。重试沿用原快照，
        应用选择前再次比较；选保留本地后镜像必须重写该文件（即使 `modified` 未变）。
    - **UUID 关联与终身不变铁律**：任务 UUID 即 `tasks.remoteId`，创建时分配；`TaskDao.update` 和
      `updateInternal(List)` 必须将已有有效 `remoteId` 钉住为 DB 现值（即使调用方传入新 UUID 也不许改），
      仅对 DB 现值为空/`"0"` 的历史行自愈。同步到另一台设备必须把该 UUID 原样写进对方 DB `tasks.remoteId`。
      **清单按 `caldav_lists.cdl_uuid` 关联，标签按 `TagData.remoteId` 关联（`tagUid` = `remoteId`）**。
      任务/清单/标签跨端导入一律只按 UUID 查找，异 UUID 直接新建，**绝不按 title/名称关联或合并**。
    - **名称唯一性规则别搞反**：**清单名允许重复**（新建/重命名仅校验 `trim()` 后非空，UI 按重名兼容显示）；
      **标签名必须唯一**（`tagdata.normalized_name` UNIQUE + ViewModel `clashes` 拦截）。二者唯一标识都是 UUID。
    - **删清单保任务（2026-12-26 起）**：删除清单只删清单与关联行，清单内任务保留并移至「我的任务」（无清单状态），
      **禁止恢复删清单连带删任务的旧行为**。所有入口（UI 删除确认、`DeletionDao`、`TaskDeleter`、
      `TasksAppFunctions.deleteList`、Git 删除回写）都必须保持这一语义；Git 回写先应用任务变更/移动，再清理仍指向
      已删清单的关联；导入存活任务若 `listUuid` 指向不存在的清单，按无清单导入，镜像后续自动剔除失效引用。
    - **单任务 JSON 自包含与字节收敛**：任务 JSON 用 `encodeDefaults = true` 显式写出全部 `Task` 字段，并内嵌
      `listUuid`/`parentUuid`/`alarms`/`geofences`/`places`/`tags`/`tagDefinitions`/`comments`/`attachments`/
      `attachmentFiles`（设备私有 `caldavTasks`/`vtodo`/本机 `_id` 不导出）。必须满足 `export(import(x)) == x`：
      导入用 `taskDao.update(..., updateTimestamp = false)`（新行直接 `taskDao.insert` 保留远端 `creationDate`），
      `parentUuid`/`listUuid` 为 null 时清空对应关联而非保留旧值或回退默认清单，墓碑按全量 `task` 字段覆盖。
      清单 JSON 剔除 `account`/`ctag`/`url`/`lastSync`；仓库布局为 `tasks/`、`lists/`、`tags/`、`places/`、`accounts/`、`meta/`。
    - **SSH 现状**：仅支持 SSH publickey（`StrictHostKeyChecking=no`），导入的无密码短语私钥存 `filesDir/ssh/`；
      改 SSH 代码以 `TasksSshSessionFactory.kt` / `SshKeyManager.kt` 源码为准（`docs/git-sync-design.md` 里部分旧代码片段
      和旧 `p_git_repo_url` 写法滞后，真实 SharedPreferences 键见 `app/src/main/res/values/keys.xml` 的 `git_sync_*`）。
    - Kotlin 块注释支持嵌套：KDoc/注释里**严禁出现 `/*` 相邻字符**（例如 `` `meta/*.json` `` 的 `/*` 会开启内层注释
      把后半文件吞掉，报 `Missing '}'` 和 EOF `Unclosed comment`）。

## 索引

现行文档（代码行为以此为准，若与源码冲突以源码为准）：

| 主题 | 文档 |
|---|---|
| 模块、flavor、debug 包名契约、技术栈、Git 同步架构摘要、**任务列表 UI 的接线（排查 UI 问题前必读）** | [`docs/architecture.md`](docs/architecture.md) |
| 构建命令、签名、JDK、ABI、模拟器装包与仪器测试约束 | [`docs/build-and-environment.md`](docs/build-and-environment.md) |
| 模拟器上手动验证 UI（装包、驱动、录屏、帧级位移测量） | [`.qoder/skills/tasks-emulator-verify/SKILL.md`](.qoder/skills/tasks-emulator-verify/SKILL.md) |
| 多语言约定（只维护 en + zh-rCN） | [`docs/i18n.md`](docs/i18n.md) |
| **Git 同步设计（增量镜像、原子回写/Checkpoint、首次对账、并发编辑保护、手动冲突处理）——随代码更新** | [`docs/git-sync-design.md`](docs/git-sync-design.md) |
| Git 同步 v2 私有方案（含第 7 节增量镜像架构） | `D:\workspace\design\TodoGit\git-sync-v2-plan.md`（仓库外，2026-12-26） |
| 设置导入导出设计 | [`docs/settings-export-import-design.md`](docs/settings-export-import-design.md) |
| 标题原地编辑 / 子任务标题原地编辑 / 点击位置光标 | [`docs/inline-task-title-editing-design.md`](docs/inline-task-title-editing-design.md)、[`docs/inline-subtask-title-editing-design.md`](docs/inline-subtask-title-editing-design.md)、[`docs/subtask-title-cursor-at-tap-design.md`](docs/subtask-title-cursor-at-tap-design.md) |
| 列表页快捷添加子任务 / 一键删除已完成子任务 | [`docs/subtask-quick-add-design.md`](docs/subtask-quick-add-design.md)、[`docs/delete-completed-subtasks-design.md`](docs/delete-completed-subtasks-design.md) |
| 清单级默认优先级 / 抽屉排序 | [`docs/list-default-priority-design.md`](docs/list-default-priority-design.md)、[`docs/drawer-sorting.md`](docs/drawer-sorting.md) |

历史归档或过期调研（**不要据此直接改代码**）：

| 主题 | 文档与状态 |
|---|---|
| 合并上游（2026-11-21 起不再适用） | [`docs/upstream-merge-conventions.md`](docs/upstream-merge-conventions.md)、[`docs/upstream-sync-2026-11-11.md`](docs/upstream-sync-2026-11-11.md) 等 `docs/upstream-sync-*.md` |
| TodoGit 独立化早期方案（已执行） | `D:\workspace\design\TodoGit\todogit-independent-plan.md`（仓库外，已执行 2026-11-21） |
| 抽屉滑动距离调研（2026-10-24，后续已重做两段式侧栏） | [`docs/navigation-drawer-swipe.md`](docs/navigation-drawer-swipe.md)（手势结论过期；`docs/drawer-sorting.md` 排序功能仍在） |
| 编译期开关关闭云账号/订阅方案（未按此实施，云功能已物理删除） | [`docs/feature-gates-design.md`](docs/feature-gates-design.md)（2026-11-12 历史方案） |
| 早期上游隐私审查报告（2026-04，精简前代码） | [`docs/privacy-audit-report.md`](docs/privacy-audit-report.md)（含云账号/OpenTasks/订阅代码，仅作背景参考） |
