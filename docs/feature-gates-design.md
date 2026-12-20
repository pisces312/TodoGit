# 路径 C：用编译期开关关闭云账户 / 订阅 / 遥测

> 状态：**方案待确认**，尚未修改任何代码。
> 基线：`2b710161cf`（上游 15.14 合并完成），调研日期 2026-11-12。
> 目标：不删代码、不换包名、继续同步上游，先把与本地任务主流程无关的联网/付费功能关掉，验证剥离边界（为后续路径 A 物理删除做准备）。

## 0. 结论先行

1. 方向可行，且**改动很小**：核心只有 2 个 `FlavorModule` 的 6 行赋值。项目已有 `PlatformConfiguration`（40 个布尔开关）与按开关过滤的账号列表，不需要新建机制。
2. 但**只改开关只关 UI，不关行为**：`TasksApplication.backgroundWork()` 与 `SyncWork.doSync()` 完全不读这些开关，关掉入口后 FCM 注册、账号轮询、后台同步仍会跑。要达到「真正关闭」，必须补 2 处守卫。
3. 反直觉事实：**正式版（generic flavor）里订阅和遥测本来就没启用**。generic 的 `billingProvider = null`、绑定 `NoOpPlayBilling`、`Inventory.hasPro` 因 `IS_GENERIC` 恒为 true，且 `app/src/generic/.../Firebase.kt` 是全 NoOp 实现。所以本轮真正要关的是**云账户/同步服务**，订阅侧只需清理残留的可见 UI（Donate 卡片、BegForMoney banner），遥测侧 generic 无需改动。
4. **C 不减包体积**：死代码仍在 APK 内。这是路径 C 的固有限制，只有路径 A 物理删除才能解决。

## 1. 现状核验（带行号）

| 事实 | 位置 |
|---|---|
| `PlatformConfiguration` 定义，6 个同步开关默认除 `supportsTasksOrg` 外全 false | `kmp/src/commonMain/kotlin/org/tasks/PlatformConfiguration.kt:5-16` |
| generic provider 把 6 个开关全开、`isLibre=true`、无 `billingProvider` | `app/src/generic/java/org/tasks/injection/FlavorModule.kt:44-73` |
| googleplay provider 全开 + `billingProvider = GOOGLE_PLAY` | `app/src/googleplay/java/org/tasks/injection/FlavorModule.kt:72-102` |
| 添加账号页已按 6 个开关过滤（`buildList` + `partition`） | `kmp/src/commonMain/kotlin/org/tasks/compose/accounts/AddAccountScreen.kt:183,202-211` |
| Works with 目录 `available` 默认 `{ true }`，仅 Google Tasks / Microsoft 两条带开关 | `kmp/src/commonMain/kotlin/org/tasks/compose/settings/WorksWithCatalog.kt:110,121,227,237` |
| 设置页「添加账号」行**无条件**显示 | `kmp/src/commonMain/kotlin/org/tasks/compose/settings/MainSettingsScreen.kt:137,153-163` |
| 无 billing 时 Pro 卡片退化成 `ProCardState.Donate`，仍会显示 | `kmp/src/commonMain/kotlin/org/tasks/viewmodel/ProCardViewModel.kt:143-144,179`；`MainSettingsScreen.kt:125` |
| 任务列表捐赠 banner：`begForMoney = !hasTasksAccount`（generic 分支） | `app/src/main/java/org/tasks/ui/TaskListViewModel.kt:287`；`app/src/main/java/org/tasks/billing/Inventory.kt:44-54` |
| 启动无条件注册：`updateTasksAccount` / `updatePurchases` / FCM / OpenTasks observer / Caldav factories / Pebble | `app/src/main/java/org/tasks/TasksApplication.kt:91,178-196` |
| 后台同步按 DB 账户类型遍历，不读任何开关 | `app/src/main/java/org/tasks/jobs/SyncWork.kt:115-171` |
| generic 遥测是 NoOp（`reportException` 只写 Timber、`getToken()` 返回 null） | `app/src/generic/java/org/tasks/analytics/Firebase.kt:21-68` |
| 遥测运行时开关（仅 googleplay 生效） | `app/src/main/java/org/tasks/preferences/Preferences.kt:277-278`；`app/src/googleplay/java/org/tasks/analytics/Firebase.kt:38-72` |
| fork 的 Git 同步 / 设置导入导出入口独立于 `PlatformConfiguration` | `app/src/main/java/org/tasks/compose/settings/BackupsScreen.kt:63-69,112-125` |

## 2. 改动清单

### P0 — 编译期开关（必做，约 12 行）

**`app/src/generic/java/org/tasks/injection/FlavorModule.kt:45-50`**：6 行 `= true` 改为 `= false`
（`supportsTasksOrg` / `supportsCaldav` / `supportsGoogleTasks` / `supportsMicrosoft` / `supportsOpenTasks` / `supportsEteSync`）。
其余字段**全部保持原值**，尤其 `isLibre = true`、`appStore = FDROID`、`supportsBackupImport`、`supportsLogExport`、`supportsWidgets`。

**`app/src/googleplay/java/org/tasks/injection/FlavorModule.kt:73-78`**：同样 6 行置 false；
`:82` 删除 `billingProvider = GOOGLE_PLAY`（否则 Pro 卡片仍是 Upgrade/Subscribed）；
`:86` `supportsDesktopLinking` 建议置 false（该链路依赖订阅）。

> `googleplay` 不在正式构建范围（`build.sh` 只出 generic）。是否一并改，见第 6 节决策点 1。

**可选（仅当要求代码库行为一致）**：`composeApp/src/fdroid/kotlin/org/tasks/di/FlavorModule.kt:17-19`、
`composeApp/src/googleplay/kotlin/org/tasks/di/FlavorModule.kt:45-47`、
`composeApp/src/desktopMain/kotlin/org/tasks/di/DesktopModule.kt:183-187`、
`composeApp/src/iosMain/kotlin/org/tasks/di/IosModule.kt:80,84`。
`composeApp` **不进 APK**，对本次目标无影响；改动只会增加上游冲突面，默认不动。

### P1 — 运行时守卫（推荐，约 20 行）

**新增派生属性**（唯一对 `kmp/commonMain` 的改动，只追加、不改现有字段）：
`kmp/src/commonMain/kotlin/org/tasks/PlatformConfiguration.kt` 末尾加
```kotlin
val cloudAccountsEnabled: Boolean
    get() = supportsTasksOrg || supportsCaldav || supportsGoogleTasks ||
        supportsMicrosoft || supportsOpenTasks || supportsEteSync
```

**`app/src/main/java/org/tasks/TasksApplication.kt`**
- `:91` `inventory.subscription.observeForever { firebase.setSku(...) }` → 包入 `if (configuration.cloudAccountsEnabled)`。
- `:99` `syncAdapters.get().sync(SyncSource.APP_RESUME)` → 同上。
- `:178-196 backgroundWork()` → 以下调用包入守卫：
  `inventory.updateTasksAccount()`、`updatePurchases()`、`scheduleConfigRefresh()`、
  `scheduleBlogFeedCheck()`、`OpenTaskContentObserver.registerObserver()`、
  `CaldavClient.registerFactories()`、`pushTokenManager.registerTokenForAllAccounts()`、
  `pebbleService.register()`。
  **保留**：`tasksPreferences` 三个复位、`NotificationSchedulerWork.enqueueWork()`、
  `scheduleBackup()`、`scheduleRefresh()`（本地任务/提醒/备份链路）。
- 需在该类补 `@Inject lateinit var configuration: PlatformConfiguration`（当前未注入，实施时先核对现有注入区）。

**`app/src/main/java/org/tasks/jobs/SyncWork.kt:115`**：`doSync()` 开头加
```kotlin
if (!configuration.cloudAccountsEnabled) return
```
使 `googleTaskJobs()` / `caldavJobs()` / OpenTasks 同步整体短路；同样需补 Hilt 注入。

### P2 — UI 洁净度（推荐，约 15 行）

| # | 问题 | 改动 |
|---|---|---|
| 1 | 关开关后设置页仍有「添加账号」行，点进去是空白页 | `MainSettingsScreen.kt` 增加 `showAddAccount: Boolean = true` 参数，`:137` 与 `:153` 条件加 `&& showAddAccount`；`app/.../settings/AndroidMainSettingsScreen.kt:29` 透传；`MainSettingsComposeFragment.kt:100-107` 传 `configuration.cloudAccountsEnabled` |
| 2 | 设置页仍显示 Donate / Pro 卡片 | `MainSettingsComposeFragment.kt:102` 改为 `proCardState = proCardState.takeIf { configuration.cloudAccountsEnabled }`（`MainSettingsScreen.kt:125` 已处理 null） |
| 3 | 关掉账号后 `begForMoney` 必然为 true，任务列表持续弹捐赠 banner | `app/src/main/java/org/tasks/ui/TaskListViewModel.kt:287` 条件追加 `&& configuration.cloudAccountsEnabled`（或 `billingProvider != null`，二者语义略有差别，见决策点 4） |
| 4 | 「Works with」页仍展示 DAVX5 / DecSync / tasks.org 等云同步条目 | 二选一：**(a) 推荐**在 `MainSettingsComposeFragment.kt:310` 隐藏 `SettingsDestination.WorksWith` 入口（改动最小）；(b) 给 `WorksWithCatalog.kt` 的 `works_with_services` / `works_with_sync` 组各条目补 `available = { it.supportsXxx }`，并去掉 `:218` 的 `showPricingIfUnsubscribed` |

### 遥测 / 订阅：本轮基本无需改动

- **generic**：`Firebase.kt` 已是 NoOp，`NoOpPlayBilling` + `NoOpPlayPurchaseStore` + `PlayPurchaseVerifier { true }`，
  `Inventory.hasPro` 恒 true。付费墙、购买流程、上报均不会触发。P2 的 #2/#3 处理完残留 UI 即可。
- **googleplay**：P0 去掉 `billingProvider` 后订阅 UI 关闭；遥测仍受 `isTrackingEnabled` 控制。
  若要硬关，改 `Preferences.kt:278` 默认 `true → false`（一处），或 `googleplay/.../Firebase.kt:38-72` 加常量守卫。
  注意 `isLibre = true` 时「收集统计」开关在 UI 上已隐藏（`HelpAndFeedbackViewModel.kt:37`）。

## 3. 明令不动（防止误伤 fork 功能）

- `supportsBackupImport`、`supportsLogExport`、`supportsWidgets`、`supportsNotifications*`、
  `supportsGeofences`、`supportsCalendarEvents`、`supportsDynamicColor` 等本地主功能开关。
- `BackupsScreen.kt` 的 Git 同步与设置导入导出行（硬编码，不受开关影响，天然保留）。
- `PlatformConfiguration.kt` 现有 40 个字段的默认值（已被 4 处 provider 全覆盖，改默认值无意义且易与上游冲突）。
- `CONTENT_PROVIDER.md`、manifest 的 provider/permission、Room 表与迁移、备份 JSON 格式 —— **C 阶段完全不碰**，
  保证旧数据与对外契约兼容。
- 不删任何文件、不改 `applicationId`、不改 flavor 结构。

## 4. 验证标准

**编译/测试（最终 commit 上跑一次，中间提交不单独验证）**
```
./gradlew :app:compileGenericDebugKotlin -PbuildAbi=arm64-v8a
./gradlew :app:compileGenericReleaseKotlin -PbuildAbi=arm64-v8a
./gradlew :app:assembleGenericDebug -PbuildAbi=arm64-v8a
./gradlew :kmp:testDebugUnitTest -PbuildAbi=arm64-v8a
./gradlew :kmp:jvmTest -PbuildAbi=arm64-v8a
```
若改了 googleplay flavor，补 `./gradlew :app:compileGoogleplayDebugKotlin -PbuildAbi=arm64-v8a` 与 `:composeApp:compileKotlinDesktop`。

**静态核验**
- Grep 确认 generic/googleplay 两个 `FlavorModule` 的 6 个 `supports*Sync` 均为 false。
- `git diff --stat` 改动文件数 ≤ 8，`CONTENT_PROVIDER.md` / manifest / Room 无 diff。
- 无新增字符串资源（本轮不加 UI 文案）。

**真机（需用户手动确认）**
- 设置页：无「添加账号」、无 Pro/Donate 卡片、无 Works with 云同步条目。
- 任务列表：无捐赠 banner。
- Git 同步往返、设置导出/导入仍可用；本地任务、提醒、重复规则、小组件正常。
- 可选：抓包确认无 `tasks.org` / FCM / CalDAV 出站请求。

## 5. 风险与上游同步成本

1. **已有账号残留**：升级用户 DB 里若已有云账号，`filteredAccounts` 仍会列出、账号详情页仍可进入。
   C 只做到「不再新增 + 后台不跑」，不清理数据。彻底清需另做迁移或引导用户手动删账号。
2. **上游冲突面**：`FlavorModule.kt` 是 15.14 billing 重构的高频改动文件；`MainSettingsScreen.kt`、
   `WorksWithCatalog.kt` 属 compose UI 迁移主线。建议 fork 改动尽量集中在 `app` 模块并加 `// fork:` 注释标记，
   每次 merge 后按 `docs/upstream-merge-conventions.md` 第 5 节复核 6 行赋值是否保留。
   `PlatformConfiguration.kt` 只追加派生属性，冲突概率低。
3. **测试**：`kmp/src/commonTest/.../PlatformRequiresProTest.kt:10-20` 自建 configuration，不受影响；
   `androidTest` 的账号测试自带账户构造，也不受影响。但 CI 的 instrumentedTest 若依赖真实服务，本轮改动不改变其构造。
4. **不减体积 / 不减依赖**：Firebase、Play Billing、CalDAV 等依赖与类仍在包内，只是不激活。
5. **P1 守卫的副作用**：跳过 `scheduleConfigRefresh()` / `scheduleBlogFeedCheck()` 会让远程配置与博客提示停止更新
   —— 这正是「关闭联网功能」的预期，但需确认没有本地功能依赖它们。真机验证覆盖此项。

## 6. 需要确认的决策点

| # | 问题 | 建议 |
|---|---|---|
| 1 | 改动范围：只改 generic（正式版）？还是 generic + googleplay + composeApp 全部？ | **只改 generic + googleplay**；composeApp 不进 APK，不动 |
| 2 | 「云账户」是否包含 tasks.org 官方账户（`supportsTasksOrg`）？ | **包含**，一起关 |
| 3 | 是否做 P1 运行时守卫（真正停后台同步/FCM/订阅轮询）？ | **做**，否则只是隐藏 UI，名不副实 |
| 4 | 是否做 P2（隐藏空入口、Donate 卡片、BegForMoney banner、Works with）？ | **做**，否则 UI 留死入口；#3 建议用 `billingProvider != null` 判断，语义更贴近「关订阅」 |
| 5 | 已有云账号数据如何处理？（保留可手动删 / 启动时自动清理） | **保留**，C 阶段不碰数据 |
| 6 | widget / 位置地理围栏 / Pebble / Tasker / AppFunctions 是否本轮一起关？ | **本轮不动**，下一轮按同一模式评估 |

## 7. 执行与提交约定

- 分 2 个提交：`① P0 开关` → `② P1+P2 守卫与 UI`。按既定规则，**只在最终 commit 上跑一次完整验证**，中间提交不单独编译。
- **只 commit，不 push**（`AGENTS.md` 硬规则 1）。
- 实施前先建分支 `feat/feature-gates`；验证通过后合回 `main`，并更新本文件状态为「已实施」。
