# 架构

多模块 Android 项目，共享逻辑通过 Kotlin Multiplatform 模块组织。

## 模块

| 模块 | 用途 |
|---|---|
| `app/` | 主 Android 应用（UI、注入、备份、Git 同步等 fork 定制集中在这里） |
| `data/` | 数据层（Room DB、DAO、实体） |
| `kmp/` | 共享代码（iCalendar 处理、本地清单、API provider、过滤器、时间格式化、设置页 Compose 等） |
| `baselineprofile/` | Baseline Profile 测试模块（`android.test` 插件，自带 `store` flavor 维度，不属于 `./build.sh` 交付） |

2026-12-26 精简后：**仅保留 Android**，已删除 `composeApp` 与 `cert4android` 模块，`kmp` 和 `data` 不再有 `jvm` target（原 `jvmCommonMain` 的实现已并入 `androidMain`）。

## 构建变体与交付

- `generic` —— 唯一交付变体，无 Google 服务。

正式版只出 `generic` + `arm64-v8a`，命令与产物路径见
[`build-and-environment.md`](build-and-environment.md#交付形态固定)。

source set：

- `main/` —— 共享代码
- `generic/` —— Android generic 变体实现

## 关键技术

- DI：Hilt / Dagger
- 数据库：Room 3（`androidx.room3`）+ KSP
- UI：Compose 与 ViewBinding/DataBinding 混合
- 网络：OkHttp（仅用于地理编码等本地辅助功能，Ktor 已移除）
- 同步：JGit（唯一同步方式；CalDAV、Google Tasks、Etebase、Microsoft To Do、OpenTasks 同步与账号体系均已物理删除，仅保留底层 Room 表结构以兼容本地数据）

## Git 同步架构（增量工作区镜像，2026-12-26 落地）

- **日常增删改只写文件、不触发网络同步**：UI 直接写 Room DB；`GitWorkingTreeMirror` 监听 Room `InvalidationTracker`（防抖 1.5s），用 `GitMirrorDao` 的轻量签名只重写变化任务的 `tasks/<uuid>.json` 等文件（`writeIfChanged` + 私有账本防误删），不做 commit/pull/push。
- **触发同步时才走完整 Git 闭环**（下拉刷新/立即同步 → `GitSyncWorker` → `GitSyncManager.syncToGit`）：全程持不可重入的 `GitRepoLock` 并暂停镜像 → 镜像对齐 DB → **先把本地工作区改动 commit** → `fetch` + 3-way `merge`（`RESOLVE`）→ 冲突则存 `GitConflictStore` 走按文件手动处理；干净合并则按 `preMergeHead..postHead` 的 tree diff 用 `GitTaskImporter` **把变更回写 Room DB**（原地 upsert、保留本机 `_id` 和远端 `modificationDate`、墓碑软删、父子二次回填）并广播刷新界面 → 再 `flushUnderLock` 对齐 → commit → 校验祖先后 push 并逐 ref 检查状态。
- **UUID 关联、终身不变与跨设备收敛红线**：任务 UUID 即 `tasks.remoteId`，创建时分配且终身不变（`TaskDao.update`/`updateInternal(List)` 强制钉住 DB 已有有效 `remoteId`），跨设备原样写入对方 DB `remoteId`，只按 UUID 关联任务（异 UUID 直接新建，绝不按 title/名称匹配）；标签同样按 UUID（`tagUid` = `TagData.remoteId`）关联。单任务 JSON 自包含：`encodeDefaults = true` 显式输出全部 `Task` 字段，并内嵌 `listUuid`/`parentUuid` 及 `alarms`/`geofences`/`places`/`tags`/`tagDefinitions`/`comments`/`attachments`/`attachmentFiles`（不导出本机私有 `caldavTasks`/`vtodo`），导入满足 `export(import(x)) == x` 字节收敛；墓碑只含全量 `task`+`listUuid` 并整行覆盖；清单剔除 `account`/`ctag`/`url`/`lastSync`。设置页提供「重建工作区并同步」（清非隐藏导出文件 → 按 DB 全量重导出 → 正常 commit/merge/push，不清 Room DB、不改写 git 历史）。详见 [`git-sync-design.md`](git-sync-design.md)。

## debug 变体的包名契约（fork 定制，容易踩）

debug 包名是 `com.pisces312.todogit.debug`（`applicationIdSuffix = ".debug"`），可与正式版共存。以下两处
**必须同时成立**，否则 Content Provider API 会静默失效：

1. `kmp/build.gradle.kts` 的 `android.buildTypes.debug` 保留
   `buildConfigField("String", "APPLICATION_ID", "\"<base>.debug\"")`。
   library 模块不吃 app 的 `applicationIdSuffix`，少了它 `TasksContract.AUTHORITY` /
   `PERMISSION_*` 在 debug 包里仍指向 `com.pisces312.todogit.api`，与合并清单注册的
   `com.pisces312.todogit.debug.api` 不一致，`TasksApiProvider` 的 `UriMatcher` 匹配不上。
2. `app/src/debug/AndroidManifest.xml` 保留红图标 `@mipmap/ic_launcher_red`（含
   `activity-alias` 的 `tools:replace`）。

（`opentasks_authority` 契约随 OpenTasks provider 一起于 2026-12-26 移除。）

## 任务列表 UI 的接线（排查 UI 问题前必读，2026-10-27 确认）

手机 APK 的任务列表使用 View 体系（非 Compose）：

- launcher `activity-alias com.todoroo.astrid.activity.TaskListActivity`（app manifest，enabled）
  → `com.todoroo.astrid.activity.MainActivity` → NavHost `HomeDestination`
  → `HomeScreen.kt`（`ListDetailPaneScaffold`）→ list pane 内嵌 `TaskListFragment`（RecyclerView）
  → `TaskViewHolder` + `task_adapter_row.xml`；detail pane 是 `TaskEditFragment`。
- `app` 模块只依赖 `data` + `kmp`；`composeApp` 模块已删除。UI 定制都落在
  `TaskViewHolder` / `task_adapter_row.xml`。

行内既有交互（评估新入口前先核对，勿冲突）：

| 手势/区域 | 语义 | 出处 |
|---|---|---|
| 行尾 48dp 箭头（非编辑态） | 唯一详情入口（fork 定制，上游无此按钮） | [`inline-task-title-editing-design.md`](inline-task-title-editing-design.md) |
| 点击标题文字 | 标题原地编辑（fork 定制；编辑态箭头变完成图标） | 同上 |
| 长按任务行 | 多选 ActionMode；手动排序模式下拖动排序（`TaskListFragment.onLongPress`） | `TaskListFragment.kt` |
| 横向拖动子任务行 | 子任务缩进/层级调整 | `DragAndDropRecyclerAdapter` |
| chip 行（标题下方第二行，`chip_group`） | 展开按钮 `SubtaskChip`（仅 `hasChildren()` 时）+ 标签/地点/清单 chip | `TaskViewHolder.kt` |

行高事实：单行任务行高由 48dp 元素（复选框、行尾箭头）锚定，标题下方有约 20dp
视觉空隙；chip 行是 `wrap_content`，渲染时行高增至约 80dp——**没有硬预留的“第二行”**。

## fork 定制一览

| 定制 | 位置 |
|---|---|
| Git 同步（JGit + mwiede jsch，增量工作区镜像 + 手动冲突处理 + 日志收集/进度条） | `app/.../backup/`；设计见 [`git-sync-design.md`](git-sync-design.md) |
| 顶栏下拉同步提示（「不再提示」永久关闭，Git 设置页可重开）、未配置 Git 下拉引导直达配置页（`MainPreferences.EXTRA_OPEN_GIT_SYNC`）、顶栏帮助按钮交互说明 | `TaskListFragment.kt`、`toolbar_pull_sync_hint.xml`、`menu_task_list_fragment_top.xml`、`MainPreferences.kt`、`GitSyncManager.isSyncConfigured()` |
| 设置导出 / 导入 | `app/`；设计见 [`settings-export-import-design.md`](settings-export-import-design.md) |
| 标题原地编辑 + 行尾详情箭头 | `app/`；设计见 [`inline-task-title-editing-design.md`](inline-task-title-editing-design.md)、[`subtask-title-cursor-at-tap-design.md`](subtask-title-cursor-at-tap-design.md) |
| 子任务标题原地编辑 | `app/`；设计见 [`inline-subtask-title-editing-design.md`](inline-subtask-title-editing-design.md) |
| 列表页原地添加子任务（长按 → FAB 变身 → chip "+" 接力） | `app/`；设计见 [`subtask-quick-add-design.md`](subtask-quick-add-design.md) |
| 详情页删除所有已完成子任务（右上角按钮） | `app/`；设计见 [`delete-completed-subtasks-design.md`](delete-completed-subtasks-design.md) |
| debug 红图标 + `.debug` 包名 | 见上一节 |
| ABI splits、环境变量签名 | `app/build.gradle.kts`；见 [`build-and-environment.md`](build-and-environment.md) |
| 多语言支持（仅维护 en + zh-rCN） | 见 [`i18n.md`](i18n.md) |

`TasksJsonImporter.kt` 与上游逐字一致：曾经叠加的"导入时跳过 Microsoft 账户"已于
2026-10-24 revert（理由见 `docs/upstream-sync-2026-10-19.md` 9.3）。
