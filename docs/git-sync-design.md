# TodoGit Git Sync 功能设计文档

> 创建时间：2026-05-01
> 状态：**已更新为「常驻增量工作区镜像 + 原生 Git 闭环」架构（2026-12-26 落地）**
> 权威方案记录：`D:\workspace\design\TodoGit\git-sync-v2-plan.md`（v2 格式/冲突处理/历史压缩 + 第 7 节增量镜像架构）。

## 一、功能概述

TodoGit 的唯一同步方式。应用内部常驻一个 Git 仓库工作区（`filesDir/git-sync/`），界面上的增删改只通过镜像器增量映射到工作区 JSON 文件，**绝不自动触发 Git 网络同步**；只有用户触发同步（下拉刷新 / 「立即同步」，走 `GitSyncWorker`）时才把工作区改动 commit、与远端 merge、把合并引入的文件变更回写 Room DB，再 push。

- 认证方式：**仅 SSH Key**（mwiede jsch，私钥存应用内部存储）
- 存储格式：**v2 一实体一文件 JSON**（pretty-print 2 空格缩进 + 确定性排序 + 剔除设备私有字段）
- 冲突处理：按文件（任务/清单）手动三选一（保留本地 / 保留远端 / 放弃合并），界面在 `GitConflictsActivity`

## 二、核心流程

### 1. 日常本地增删改（离线、无网络）
```
Room DB 增删改
  → InvalidationTracker Flow（防抖 1.5s，暂停/冲突期间打 pendingFlush 补刷标记）
  → GitWorkingTreeMirror.flushNow()（持 GitRepoLock，已建立同步基线才写入）
  → 用 GitMirrorDao 轻量投影计算每任务 64 位签名（modified/deleted/parent + 子表哈希排序折叠）
  → 仅签名变化或磁盘文件缺失的任务批量 taskDao.fetch 后序列化
  → writeIfChanged（字节一致不写盘）；按私有账本只删“曾被本机镜像且已从 DB 物理删除”的文件
  → 更新 filesDir/git-sync-mirror-ledger.json（账本在仓库外，不进 git）
```
此过程**只做工作区文件更新，不执行 commit / pull / push**。

### 2. 触发同步（`GitSyncManager.syncToGit`）
```
GitRepoLock.withLock + setPaused(true)（全程排他）
  → clone（若未初始化）/ 先恢复 Room 中的待回写批次
  → 切换分支前提交当前已对账分支的本地改动
  → 分支尚无基线时，先比较原始提交树与 Room，完成首次对账
  → mirror.flushUnderLock() 对齐当前 DB → 工作区
  → commitWorkingTreeIfNeeded（先本地提交工作区改动，绝不先 reset --hard）
  → 在 Room 记录当前分支和 preMergeHead → mergeRemote（fetch + merge RESOLVE）
       ├─ 冲突：存 GitConflictStore，等待用户选择并提交合并
       └─ 合并提交完成（自动或手动）：从 preMergeHead..HEAD 的提交树读取任务、清单和标签完整差异
           → 比较待回写任务的本地修订，若同步期间又改过同一 UUID，先保留两份版本并等待选择
           → 同一个 Room 事务应用差异并清除待回写标记 → broadcastRefresh() 通知界面刷新
  → mirror.flushUnderLock()（用合并后 DB 再对齐一次，writeIfChanged 消除往返差异）
  → stageAll + 有改动则 commit
  → 祖先校验（origin 必须包含在本地 HEAD 中）+ git push + 逐 ref 状态校验（必要时 lsRemote 兜底）
finally: setPaused(false)（若有 pendingFlush 自动补刷）
```

首次对账按 UUID 比较任务、清单和标签。相同 JSON 直接接受，只有远端存在的项目导入 Room，只有本地存在的项目在对账后镜像到工作区。双方都有同一 UUID 且内容不同的项目保存两份快照，由现有冲突页逐项选择。等待选择期间，Room 和 clone 的原始提交保留各自版本。应用选择时重新比较快照，再把远端选项和首次检查点写入同一个 Room 事务。若本地在等待期间有新编辑，冲突页刷新后再选择。

常规同步用合并前提交里的任务 JSON 作为该 UUID 的修订快照，Room 检查点保存该提交。回写事务先比较当前 Room、快照和合并结果。本地与快照、合并结果都不同时，暂停整批回写并显示「保留本地」和「使用合并版本」。重试沿用原始快照，应用选择前再次比较。选择保留本地时，镜像会重新写出该任务，即使任务的修改时间没有变化。

删除清单时只移除该清单的关联行，存活任务仍可在「我的任务」中查看。Git 回写先应用任务变更，再移除仍指向已删清单的关联。导入存活任务时，若 `listUuid` 指向的清单已不存在，按无清单导入，增量镜像会将该任务文件中的失效引用移除。

### 3. 底部同步进度条展示与退出（`TaskListFragment`）
- 运行中：收起显示当前主要步骤，点标题展开完整同步日志（可复制/分享）；点 `×` 仅隐藏本轮运行中的面板，下一轮新同步自动复位显示。
- **同步成功且收起**：3 秒后自动消失；若用户已展开查看日志则不自动收起消失，点「确定」或 `×` 关闭。
- **同步失败（`failedStep != null`）**：**自动展开日志详情**，且**永不自动消失**——即使用户随后手动折叠标题栏，面板也继续保留，必须等用户点击 `×` 或「确定」手动关闭。

## 三、文件存储路径

| 路径 | 用途 |
|---|---|
| `context.filesDir/git-sync/` | Git 仓库根目录（clone 目标、常驻工作区） |
| `context.filesDir/git-sync/tasks/<uuid>.json` | 自包含单任务文件：`encodeDefaults=true` 全量 `Task` 字段 + `listUuid`/`parentUuid` + `alarms`/`geofences`/`places`/`tags`/`tagDefinitions`/`comments`/`attachments`/`attachmentFiles`（墓碑只含全量 `task`+`listUuid`） |
| `context.filesDir/git-sync/lists/<uuid>.json` | 清单定义（文件名与 JSON `uuid` 一致，剔除 `account`/`ctag`/`url`/`lastSync`） |
| `context.filesDir/git-sync/tags/<uuid>.json` | 标签定义（文件名与 JSON `remoteId` 均为 `TagData.remoteId` UUID） |
| `context.filesDir/git-sync/places/`、`accounts/` | 地点、本地账户定义（`accounts` 剔除 `lastSync`） |
| `context.filesDir/git-sync/meta/` | `manifest.json`（format=2, epoch）、`filters.json`、`task-list-metadata.json`、`task-attachments.json` |
| `context.filesDir/git-sync-mirror-ledger.json` | 镜像器私有账本（记录本机写过的实体键，防误删远端克隆文件） |
| `context.filesDir/git-sync/.git/` | Git 元数据 |
| `context.filesDir/ssh/` | SSH 私钥存储目录 |

所有文件均在应用内部存储，无需外部存储权限，卸载时随应用一起清除。

## 四、Git 配置项（Preferences）

| 偏好项 | 类型 | 默认值 | 说明 |
|---|---|---|---|
| `p_git_sync_enabled` | Boolean | false | 启用/禁用 Git 同步 |
| `p_git_repo_url` | String | "" | SSH 远程地址，如 `git@github.com:user/tasks-backup.git` |
| `p_git_branch` | String | "main" | 分支名 |
| `p_git_author_name` | String | "" | Commit 作者名 |
| `p_git_author_email` | String | "" | Commit 邮箱 |
| `p_git_last_sync` | Long | 0 | 上次成功同步时间戳 |

## 五、SSH Key 管理

### 5.1 SshKeyManager

```
com.pisces312.todogit.backup.SshKeyManager
├── importKey(uri: Uri)     — 从 SAF 文件选择器导入私钥到内部目录
├── getKeyPath(): File      — 返回内部 key 文件路径 (filesDir/ssh/private_key)
├── hasKey(): Boolean       — 是否已导入 key
├── deleteKey()             — 删除已导入的 key
└── validateKey(): Boolean  — 用 JSch KeyPair.load 验证 key 格式
```

### 5.2 导入流程

1. 用户点击「选择 SSH Key」→ SAF 文件选择器
2. 用户选中私钥文件（id_rsa / id_ed25519 等）
3. ContentResolver 读取文件内容
4. 复制到 `context.filesDir/ssh/private_key`
5. JSch KeyPair.load 验证格式
6. 成功：显示 key 文件名 + 删除按钮；失败：提示无效 key

### 5.3 安全注意

- Key 存在 `filesDir/ssh/`，其他 app 无法访问
- 不存储 passphrase（与 M2Git 一致，要求用户使用无密码 key 或每次输入）
- 卸载时 key 随内部存储清除

## 六、Git 同步核心类

### 6.1 TasksSshSessionFactory

参照 M2Git 的 `SGitSessionFactory`：

```kotlin
class TasksSshSessionFactory(
    private val sshKeyPath: File
) : JschConfigSessionFactory() {

    override fun configure(host: Host, session: Session) {
        session.setConfig("StrictHostKeyChecking", "no")
        session.setConfig("PreferredAuthentications", "publickey")
        val userInfo = CredentialsProviderUserInfo(session, JschCredentialsProvider())
        session.setUserInfo(userInfo)
    }

    override fun createDefaultJSch(fs: FS): JSch {
        val jsch = JSch()
        jsch.addIdentity(sshKeyPath.absolutePath)
        return jsch
    }
}
```

### 6.2 GitTransportCallback

参照 M2Git 的 `SgitTransportCallback`：

```kotlin
class GitTransportCallback(
    private val sshKeyPath: File
) : TransportConfigCallback {

    private val sshSessionFactory = TasksSshSessionFactory(sshKeyPath)

    override fun configure(transport: Transport) {
        if (transport is SshTransport) {
            transport.sshSessionFactory = sshSessionFactory
        }
    }
}
```

### 6.3 同步相关核心类（2026-12-26 重构后）

| 类 | 职责 |
|---|---|
| `GitSyncManager` | 同步总控：`syncToGit` / `rebuildWorkspaceAndSync`（包装排他锁 + mirror 暂停）、`syncToGitLocked(rebuildWorkspace)`（内部主流程）、`mergeRemote`、`resolveConflicts`、`abortMerge`、`resetLocalRepo`（suspend）、`GitSyncEvents` 步骤进度上报 |
| `GitMergeImporter` | 计算两个提交树之间的差异，读取合并提交里的文件，整批回写 Room 并提交同步检查点 |
| `GitWorkingTreeMirror` | 常驻增量工作区镜像器：监听 Room 失效通知，按任务签名只重写变化文件；只写文件，不做任何 git 网络/commit 操作；`rebuildWorkspaceUnderLock(repoDir)` 清非隐藏导出数据后从 DB 全量重导出并重建缓存/账本 |
| `GitMirrorDao`（`data` 模块） | 轻量签名投影查询（`tasks` + `alarms`/`tags`/`geofences`/`caldav_tasks`/`attachment`/`userActivity`） |
| `GitTaskImporter` | 把 `tasks/`、`lists/`、`tags/` 的 JSON 原地 upsert 进 Room DB（保留本机 `_id` 和远端 `modificationDate`），处理墓碑、父子链接二次回填、远端删除 |
| `GitRepoLock` | 全仓库共享的协程 `Mutex`（**不可重入**）：所有工作区写入与 JGit 写操作都必须在其锁内串行执行 |
| `GitJsonExporter` | 构建确定性的任务/清单/标签 JSON 文本（`buildTaskJson`、`buildListJson`、`buildTagJson`），`exportTo` 仅保留作全量重建工具，常规同步不再调用 |

### 6.4 并发与锁硬约束

- `GitRepoLock` 内部是不可重入的 `Mutex`，`syncToGit` 持有锁后内部调的是私有 `syncToGitLocked`（同理 `resolveConflicts` → `resolveConflictsLocked`、`flushNow` → `flushUnderLock`）。**锁内严禁调用公开包装方法（会自死锁）**。
- 镜像器在同步和冲突解决期间 `paused = true`；暂停期间产生的 DB 变更置 `pendingFlush`，恢复非暂停时自动补刷一次。
- 回写失败会回滚这批 Room 更改并保留 `git_sync_checkpoint` 的待回写标记。后台镜像暂停写工作区，下次同步先从原始合并起点重放，再提交和推送。

### 6.5 设置页「重建工作区并同步」

Git 同步设置 → 同步操作区 →「重建工作区并同步」（`GitSyncScreen` → `GitSync.kt` 弹确认框 → `GitSyncViewModel.rebuildWorkspace()` → `GitSyncManager.rebuildWorkspaceAndSync()`）：

1. 全程持有 `GitRepoLock` 并暂停后台镜像，先在 `syncToGitLocked(rebuildWorkspace = true)` 中完成 clone/校验/切到目标分支。
2. 已提交但尚未回写的合并先恢复；仍未提交的冲突可通过 `git reset --hard HEAD` 放弃，并清空冲突记录与对应的待回写标记。
3. `rebuildWorkspaceUnderLock(repoDir)` 删除工作区根目录下所有**非隐藏**文件/目录（`tasks/`、`lists/`、`tags/`、`meta/`、遗留 `tasks.json` 等；保留 `.git`、`.gitignore` 等点开头项），调用 `GitJsonExporter.exportTo` 从当前 DB 全量重导出，再执行一次同目录 `flushUnderLock(repoDir)` 只填充签名缓存与账本（字节相同不重写）。
4. 紧接着执行正常 `syncToGit` 后半段：提交本地重建 diff（本地没有而远端仓库旧的文件会在此记录为删除）→ `fetch` + 三路 `merge`（**不 force push、不重写远端历史**，其他设备后续正常 pull 即可快进/合并）→ 按 `preMergeHead..postMergeHead` diff 把远端侧干净合入的改动回写 Room DB → 再对齐一次工作区 → 推送并逐 ref 校验。
5. 若某文件在远端被修改而本地重建删掉了它（modify/delete 冲突），仍会进入按文件手动冲突处理页，不会静默丢数据。

## 七、GitJsonExporter — 跨设备收敛的 JSON 规范

`GitJsonExporter` 的输出必须满足“**序列化 → 导入另一台设备 DB → 再序列化 = 字节完全一致**”，否则不同步每次 pull 都会把本地再编码差异当改动反复 commit，造成双端乒乓覆盖。为此：

- **任务 UUID 创建时分配、终身不变并写入对方 DB**：`Task.remoteId` 默认 `UUIDHelper.newUUID()`，`TaskCreator`/`createBlankTask`/`TaskDuplicator` 创建时即分配，`TaskDao.createNew` 兜底非空非 `"0"`（`NO_UUID`）；**`TaskDao.update` 与批量 `TaskDao.updateInternal(List)` 会把已存在有效 `remoteId` 强制钉住为 DB 中的现值**，即使调用方误传新 UUID/`"0"` 也不会改变已有任务的 UUID，仅当 DB 现值本身为空/`"0"` 时才自愈分配。镜像器 flush 也会自愈历史空 `remoteId` 行。导入时以文件名 `tasks/<uuid>.json` 的 UUID 或 `task.remoteId` 为准**显式写入 `tasks.remoteId`**（绝不写 `"0"`），只按 `taskDao.fetch(uuid)` 匹配已有任务——**不同 UUID 一律作为新任务插入（即使标题相同也绝不按 title/名称关联或合并）**。清单 UUID（`lists/<uuid>.json` → `caldav_lists.uuid`）同理原样保留（仅 `account` 映射为本机 `TYPE_LOCAL` 账户）。
- **单任务 JSON 自包含（含全部任务数据字段）**：`gitJson` 开启 `encodeDefaults = true` + `explicitNulls = true`，因此 `task` 对象**显式包含全部 22 个可序列化 `Task` 字段**（`title`、`priority`、`dueDate`、`hideUntil`、`creationDate`、`modificationDate`、`completionDate`、`deletionDate`、`notes`、`estimatedSeconds`、`elapsedSeconds`、`timerStart`、`ringFlags`、`reminderLast`、`reminderDismissed`、`recurrence`、`repeatFrom`、`calendarURI`、`remoteId`、`isCollapsed`、`order`、`readOnly`；本机 `_id` 与 `parent` 行 id 为 `@Transient`，分别由文件名/`remoteId` 和 `parentUuid` 表达）。正常任务顶层键固定为：`task`、`listUuid`（非空时）、`parentUuid`（非空时）、`alarms`、`geofences`、`places`（geofence 引用的完整 `Place` 定义）、`tags`（`{name, tagUid}`）、`tagDefinitions`（完整 `TagData`）、`comments`、`attachments`（链接 `attachmentUid`）、`attachmentFiles`（完整 `TaskAttachment`：`remoteId`/`name`/`uri`）。因此**单独拿这一个 JSON 文件到另一台设备导入，无需先导入 tags/places 文件就能完整还原任务及其子数据**。清单归属通过 `listUuid` 引用已存在的清单定义。
- **有效引用的无损导入恒等式 `export(import(x)) == x`**（防乒乓的根本保证）：
  - 更新已有任务 `taskDao.update(..., updateTimestamp = false)`；新任务 `id = NO_ID` 直接 `taskDao.insert`（绕过 `createNew` 把 `creationDate == 0` 改成当前时间的行为）；
  - 评论直接 `userActivityDao.insert` 保留 `created` 原值（绕过 `UserActivityDao.createNew` 把 `created == 0L` 改成当前时间）；
  - `parentUuid` 为 null 时 `parent` 置 `0`（不保留旧 `existing.parent`）；同批父任务后导入由 `applyParentLinks` 二次回填；
  - 存活任务的 `listUuid` 为 null 或清单不存在时，清除该任务的 `caldav_tasks` 关联；清单存在时保留该 `listUuid`；
  - 附件先 upsert `attachmentFiles` 到 `attachment_file`（按 `file_uuid` 查旧行原地 `update`，避免 `REPLACE` 触发 FK 级联删链接），再重建 `attachment` 链接；
  - 标签先 upsert `tagDefinitions`，cross-ref `tags.name` 取 `tagdata.name` 保证重导出一致。
- **标签也按 UUID 关联（绝不按名字关联）**：`tags` 数组元素为 `{name, tagUid}`，其中 `tagUid` = `TagData.remoteId`（跨设备稳定 UUID，`tags.tag_uid` 与 `tagdata.remoteId` 存的都是它）；从 `tagDataDao.getTagDataForTask` 取值保证 `name` 为最新规范名称并按 `tagUid` 排序。导入时：
  - 先导入 `tags/<uuid>.json`（`GitMergeImporter` 顺序：`list upsert → tag upsert/delete → task upsert → parentLinks → task delete → list delete`，初始对账和手动解冲突后的回写使用同一顺序）；
  - `upsertTagDefinition` 保证 `tagdata` 中存在 `remoteId == uuid` 的行：若同名（`UNIQUE(normalized_name)`）被另一 UUID 的行占用（如两台设备离线各自建了同名标签），把该旧行的任务 cross-ref（`tags.tag_uid`）整体迁移到目标 UUID 并收敛到目标 UUID，避免唯一索引冲突和 tagUid 乒乓；
  - 标签重命名沿用同一 UUID 原地更新 `tagdata.name` 并通过 `tagDao.rename` 更新关联显示名；
  - 任务内 cross-ref 直接替换为精确 `(tagUid, name)`（不走 `applyTags(names)` 按名字查建）；仅当 ref 缺 `tagUid`（早期中间版本文件）时兼容回退；
  - 旧版 64 位十六进制 sha256 文件名标签文件在同步时由 `cleanupLegacyTagFiles()` 自动清理。
- **绝不导出 `caldavTasks` 与 `vtodo`**：`caldavTasks` 含本机 `cd_remote_id`/`etag`/`isMoved` 等；`vtodo` 来自按本机账户 UUID 和本机 `cd_remote_id` 寻址的本地磁盘缓存，跨设备读不到会忽有忽无。
- **墓碑（`deletionDate > 0`）只输出全量 `task` + `listUuid`**，不输出子表数组，避免本地异步清理时机改变 JSON 字节；导入墓碑分支也必须**用远端 `task` 全字段原地覆盖**（不能只改 `deletionDate`/`modified` 导致标题仍是旧值而重导出冲突），满足墓碑自身字节收敛。从未在本机见过的 UUID 墓碑不落库。
- `lists/<uuid>.json` 剔除 `account`、`ctag`、`url`、`lastSync`。
- `tags/<uuid>.json` 文件名取 `tagFileKey(TagData.remoteId)`（即 UUID 本身），`buildTagJson` 完整保留 `remoteId`。

| | `TasksJsonExporter`（本地备份文件） | `GitJsonExporter`（Git 仓库工作区） |
|---|---|---|
| 用途 | 用户手动备份/恢复 JSON 文件 | Git 同步的工作区镜像格式 |
| 文件粒度 | 单文件包含全部实体 | 一任务/清单/标签一文件 |
| 关联表达 | 依赖 `caldavTasks` 行 | 用稳定的 `listUuid` / `parentUuid` |
| 设备私有字段 | 备份场景需要保留恢复 | 剔除本机私有项（`account`、`caldavTasks`/`vtodo`、本机自增 `_id` 等）；保留跨设备 UUID（`task.remoteId`、`tagUid`） |

## 八、依赖

在 `app/build.gradle.kts` 中添加：

```kotlin
// JGit 核心
implementation("org.eclipse.jgit:org.eclipse.jgit:6.10.1.202505221210-r")
// JGit SSH (JSch 后端)
implementation("org.eclipse.jgit:org.eclipse.jgit.ssh.jsch:6.10.1.202505221210-r")
// JSch 替代版（安全修复）
implementation("com.github.mwiede:jsch:0.2.11")
```

### 依赖冲突处理

M2Git 使用 `configurations.all` 替换原版 jsch：
```groovy
details.useTarget("com.github.mwiede:jsch:0.2.11")
```
Tasks 项目同样需要此替换。

### ProGuard 规则

需在 `app/proguard.pro` 添加 JGit keep 规则（待确认具体内容）。

## 九、UI 设计

### 9.1 入口

在现有 Backups 设置页（`Backups.kt` / `BackupsScreen`）中新增「Git 同步」区域，
或新建独立 Fragment `GitSync.kt`，从设置主页导航进入。

### 9.2 界面元素

- Switch：启用/禁用 Git 同步
- TextField：SSH 仓库地址（`git@...`）
- TextField：分支名（默认 main）
- TextField：作者名
- TextField：作者邮箱
- Button：「选择 SSH Key」→ SAF 文件选择器
- Text：已导入 key 的文件名 + 删除按钮
- Button：「立即同步」
- Text：上次同步时间
- Text：同步状态（进行中 / 成功 / 失败）

### 9.3 查看 JSON 内容入口

在 Git 同步设置区域添加「查看 JSON」按钮，点击后：

1. 读取 `context.filesDir/git-sync/tasks.json` 文件内容
2. 在新页面/对话框中以只读方式展示 JSON 文本
3. 如果文件不存在（尚未同步过），显示「尚未导出」提示

**实现方式**：新增 `JsonViewerActivity` 或 Compose Dialog，读取文件内容并以
语法高亮或纯文本方式展示。文件可能较大，使用 `ScrollView` 或 LazyColumn。

**UI 元素**：
- Button：「查看 JSON」— 位于「立即同步」按钮附近
- 页面/Dialog：只读文本展示，支持滚动
- 可选：复制到剪贴板按钮

## 十、错误处理

| 场景 | 处理 |
|---|---|
| SSH key 未配置 | Toast 提示先导入 key |
| 仓库地址为空 | Toast 提示先配置地址 |
| 网络失败 | Toast 提示网络错误，可重试 |
| SSH 认证失败 | Toast 提示检查 key 是否匹配 |
| Push 拒绝（非 fast-forward） | 自动 pull → rebase → 重试 push |
| 本地 repo 损坏 | 删除本地 repo 目录，重新 clone |
| Clone 失败 | Toast 提示，保留错误详情 |

## 十一、新增/修改文件清单

| 文件 | 操作 | 说明 |
|---|---|---|
| `app/build.gradle.kts` | 修改 | 添加 JGit + JSch 依赖 |
| `app/proguard.pro` | 修改 | JGit keep 规则 |
| `org/tasks/backup/SshKeyManager.kt` | 新建 | SSH Key 导入/管理 |
| `org/tasks/backup/GitJsonExporter.kt` | 新建 | Git-diff 友好的 JSON 导出 |
| `org/tasks/backup/GitSyncManager.kt` | 新建 | Git 同步核心逻辑 |
| `org/tasks/backup/TasksSshSessionFactory.kt` | 新建 | JGit SSH Session Factory |
| `org/tasks/backup/GitTransportCallback.kt` | 新建 | SSH Transport 回调 |
| `org/tasks/backup/GitSyncWorker.kt` | 新建（可选） | WorkManager 后台同步 |
| `org/tasks/preferences/fragments/GitSync.kt` | 新建 | 设置页 UI |
| `org/tasks/preferences/fragments/GitSyncViewModel.kt` | 新建 | UI 状态管理 |
| `org/tasks/backup/JsonViewerActivity.kt` | 新建 | JSON 内容查看页面 |
| strings / 界面 资源 | 修改 | 新增文案 |

## 十二、参考：M2Git 关键文件映射

| M2Git 文件 | Tasks 对应 | 说明 |
|---|---|---|
| `CommitAction.java` | GitSyncManager | commit 触发逻辑 |
| `CommitChangesTask.java` | GitSyncManager.syncToGit() | add + commit 实现 |
| `PushAction.java` / `PushTask.java` | GitSyncManager.syncToGit() | push 实现 |
| `SGitSessionFactory.java` | TasksSshSessionFactory | SSH session 配置 |
| `SgitTransportCallback.java` | GitTransportCallback | Transport 回调 |
| `PrivateKeyUtils.java` | SshKeyManager | key 文件管理 |
| `Repo.java` | GitSyncManager | repo 模型（简化版） |

## 十三、后续迭代（暂不实现）

- [ ] 自动定时同步（WorkManager）
- [ ] SSH passphrase 输入弹窗
- [ ] 数据拆分多文件导出
- [ ] 同步历史记录
- [ ] 多仓库支持
