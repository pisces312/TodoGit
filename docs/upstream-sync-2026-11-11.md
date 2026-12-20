# 上游同步记录（2026-11-11）

本文记录把 `upstream/main`（tasks/tasks）合并进 fork 的一次执行。约定见
[`upstream-merge-conventions.md`](./upstream-merge-conventions.md)。

## 1. 概要

| 项 | 值 |
|---|---|
| 分叉点 | `2bf1be927b`（`Create a copy of internal backup before restoring`，2026-10-26） |
| 上游新增提交 | 146（无 merge commit） |
| fork 独有提交 | 58 |
| 合并提交 | `e4446588b8` `Merge upstream/main (146 commits, 15.14) into fork` |
| 回滚点 | `backup/pre-upstream-sync-20261111` → `baf234c97a` |
| 同步分支 | `sync/upstream-20261111`（已快进 main，分支保留） |
| 变更规模 | 250 个文件，+14721 / −3356 |
| 上游版本 | 15.14 / 151400（tag `15.14-beta01`），随合并带入；fork 未 bump、未出包 |

上游 146 个提交的构成：

| 类别 | 数量 | 说明 |
|---|---|---|
| Stripe / Google Play 订阅 / 付费墙 | ~70 | 新增 `:googleplay` 共享 billing 模块、`CompositeSubscriptionProvider`、`BillingCatalog`（原 `StripeCatalog`）、`PaywallGate`、`RestoreWithStripe`、restore purchase 流程、Play 价格与收据校验 |
| 翻译（Weblate） | ~60 | 新增/更新 hy、uz、da、sr、ko、nl、fr、ru、de、eo、et、tr、zh-rCN 等 |
| 日志与容错 | ~8 | `FileLogWriter` 写失败不抛、`KermitSlf4jProvider`、desktop `ExceptionThrottle`、CalDAV 日志 |
| 依赖与其它 | ~8 | `appfunctions` alpha11→rc01、`slf4j-api 2.0.19`、排除 `slf4j-jdk14`、`MainDispatcherRule`、R8 clash 修复、widget 偏好清理 |

## 2. 操作步骤

```bash
git fetch upstream --tags && git fetch origin
git branch backup/pre-upstream-sync-20261111 main
git switch -c sync/upstream-20261111
git merge upstream/main --no-edit            # 1 个文本冲突
# 解决 VTodoFieldFidelityTest.kt（import 区）；修复 FileLogWriter.kt 语义冲突
git add kmp/src/commonMain/kotlin/org/tasks/logging/FileLogWriter.kt
git commit -m "Merge upstream/main (146 commits, 15.14) into fork"
git switch main && git merge --ff-only sync/upstream-20261111
```

合并前用 `git merge-tree --write-tree --name-only HEAD upstream/main` 预演，与实际合并一致：
14 个双方都改过的文件中 13 个自动合并成功，仅 1 个文本冲突。**但其中 1 个「自动合并成功」的文件
产生了语义冲突并在编译期才暴露**（见第 3 节）。

## 3. 冲突清单与处理决定

| 文件 | 冲突原因 | 处理 |
|---|---|---|
| `kmp/src/jvmTest/kotlin/org/tasks/icalendar/VTodoFieldFidelityTest.kt` | 双方都改 import 区，且都针对 floating iCal 时间的 JVM 默认时区依赖 | **保留 fork 语义 + 叠加上游**：保留 `com.pisces312.todogit.time.DateTime` 与时区无关的 `DateTime(1998,4,15,0,0).millis` 断言，同时加入上游 `@BeforeTest` / `@AfterTest` 把 JVM 默认时区固定为 UTC。理由：fork 的 `645784e2c2` 同时改了生产代码 `kmp/.../caldav/Task.kt` 的 `utcTimestamp()`（把无 Z 的 CREATED / LAST-MODIFIED / DTSTAMP 按 UTC 重读），该定制必须保留，因此不能采用上游「恢复硬编码 epoch」的写法；UTC pin 与本断言兼容且让测试更确定 |
| `kmp/src/commonMain/kotlin/org/tasks/logging/FileLogWriter.kt` | **非文本冲突的语义冲突**：上游把 `sink` 从 `BufferedSink` 改成 `BufferedSink?`（`openSink()` 失败返回 null、`write()` 捕获 `IOException`），fork 的 `close()`（`60aecf31d9` 关闭桌面日志文件）仍写 `sink.close()` | 改为 `sink?.close()`。首次编译在 `:kmp:compileDebugKotlinAndroid` 报 `Only safe (?.) or non-null asserted (!!.) calls are allowed on a nullable receiver of type 'BufferedSink?'`。`merge-tree` 未列出此文件，说明「自动合并成功 ≠ 语义兼容」 |

其余 12 个双方都改过的文件自动合并后已逐一抽查 fork 定制仍在（见第 5 节）：
`app/build.gradle.kts`、`app/src/main/java/com/todoroo/astrid/activity/TaskListFragment.kt`、
`ApplicationModule.kt`、`composeApp/.../App.kt`、`CoreModule.kt`、`gradle.properties`、
`kmp/build.gradle.kts`、`composeResources/values{,-zh-rCN}/strings.xml`、
`kmp/.../TasksPreferences.kt`、`Task.kt`、`FileLogWriterTest.kt`。

## 4. 上游结构性变更（本次需要留意的五处）

1. **新增 `:googleplay` 共享 billing 模块**（`Move play billing into a shared module`）：
   `settings.gradle.kts` 加 include；`app` / `composeApp` 的 `googleplayImplementation` 从
   `libs.play.billing.ktx` 改指 `projects.googleplay`；模块启用 `testFixtures`，
   `app` 增加 `testGoogleplayImplementation(testFixtures(projects.googleplay))`；
   `gradle.properties` 加实验开关 `android.experimental.enableTestFixturesKotlinSupport=true`；
   `composeApp` 的 googleplay flavor 设 `isDefault = true`。
2. **app 的 billing 分层重构**：删除 `app/src/main/.../billing/{AndroidSubscriptionProvider,
   BillingClient,Sku,UnrecoverableBillingException}.kt` 与两个 flavor 下的
   `BillingClientImpl` / `Purchase` / `SignatureVerifier` / `Security`；generic 换成
   `NoOpPlayBilling` + `NoOpPlayPurchaseStore`，googleplay 换成
   `PreferencesPlayPurchaseStore`；`Inventory` 与 `PurchaseActivityViewModel` 改造。
   正式版仍构建 generic，本机已补编译 googleplay 变体。
3. **kmp 增加 Play 抽象与订阅聚合**：`androidMain` 新增 `PlayBilling` / `PlayCatalog` /
   `PlayPurchases` / `PlaySubscriptionProvider` 等；commonMain 新增
   `CompositeSubscriptionProvider`、`BillingCatalog`（`StripeCatalog` 重命名）、`PaywallGate`、
   `RestoreWithStripe`、`InstallId`、`PurchaseTerms`；`KermitSlf4jProvider` 通过
   `META-INF/services` 注册。
4. **日志容错**：`FileLogWriter` 的 sink 可空 + 捕获 `IOException`；desktop 加
   `ExceptionThrottle`；上游明确「Don't throw when log writes fail」。这是第 3 节语义冲突的根因。
5. **CI 变化**：上游 `.github/workflows/check.yml` 的 JVM tests 增加
   `googleplay:createDebugUnitTestCoverageReport` 并上传该模块报告。fork 的
   `fork-check.yml` 调用的正是这个文件，push 后新 job 会随 CI 生效。

依赖变化：`appfunctions` 1.0.0-alpha11 → rc01；新增 `slf4j-api 2.0.19`，app / kmp 排除
`slf4j-jdk14`；5 个 `deps_*.txt` 全量更新（自动合并无冲突，内容取上游）。

## 5. fork 功能核验表（合并约定第 5 节）

| 检查项 | 结果 |
|---|---|
| 5.1 `opentasks_authority` | `app/build.gradle.kts:61` defaultConfig + `:103` buildTypes.debug 覆盖均在；逆向校验 debug=`com.pisces312.todogit.debug.opentasks`、release=`com.pisces312.todogit.opentasks` |
| 5.2 debug 独立包名与图标 | `applicationIdSuffix=".debug"` 在；合并清单 `android:icon`/`roundIcon`=`@mipmap/ic_launcher_red`；自定义权限均为 `com.pisces312.todogit.debug.permission.*`，无裸 `com.pisces312.todogit.permission.*`；`kmp/build.gradle.kts:258` 的 `APPLICATION_ID` 带 `.debug` |
| 5.3 构建与签名定制 | `splits.abi` + `-PbuildAbi` 生效；`signingConfigs.release` 只读 4 个环境变量；JGit 三件套 + `app/proguard.pro` 的 keep 规则在；`oss-licenses-plugin` 仍启用；`HelpAndFeedback.canOpenThirdPartyLicenses()` 未被覆盖 |
| 5.4 google-services 双 client | `app/google-services.json` 同时含 `com.pisces312.todogit` 与 `com.pisces312.todogit.debug`；debug/release 整包均通过 |
| 5.5 版本号 | `version.properties` = 15.14 / 151400（偶数，满足 settings.gradle.kts 断言） |
| 5.6 fork 功能与文案 | `app/src/main/java/org/tasks/backup/Git*.kt` 5 个文件在；`strings.xml` 中 `git_sync*` / `export_settings` / `import_settings` 共 34 条；两个 `BuildSetup.kt` 的 `GitSyncLogCollector.timberTree` 在；kmp en/zh 的 `drawer_sort_*`、`drawer_reorder_hint`、`app_default` 各 1 条均在 |
| 5.7 语言资源 symlink | `app/src/main/res` 与 `kmp/.../composeResources` 下均无 `values-in` / `values-iw` 残留（上游本次改的是 `values-he`） |
| 5.8 bundled sqlite 与备份 | `ProductionModule.kt:45` 仍调 `setBundledDriver()`，`data/.../DatabaseBuilder.kt:81` 定义未变 |

`gradle.properties` 保留了 fork 的 `kotlin.daemon.jvmargs=-Xmx4G` 与转义风格，仅追加上游一行。

## 6. 验证命令与结果

| 命令 | 结果 |
|---|---|
| `./gradlew :app:compileGenericDebugKotlin -PbuildAbi=arm64-v8a` | 通过（修复语义冲突后） |
| `./gradlew :app:compileGenericReleaseKotlin -PbuildAbi=arm64-v8a` | 通过 |
| `./gradlew :app:assembleGenericDebug -PbuildAbi=arm64-v8a` | 通过 |
| `./gradlew :app:assembleGenericRelease -PbuildAbi=arm64-v8a -x uploadCrashlyticsMappingFileGenericRelease` | 通过（env var 签名） |
| `./gradlew :kmp:testDebugUnitTest -PbuildAbi=arm64-v8a` | 通过 |
| `./gradlew :kmp:jvmTest -PbuildAbi=arm64-v8a` | 通过（覆盖冲突文件 `VTodoFieldFidelityTest`） |
| 额外：`:app:compileGoogleplayDebugKotlin`、`:composeApp:compileKotlinDesktop` | 均通过（上游改动集中在 googleplay / 桌面，generic 编译不覆盖） |
| `aapt2 dump badging` | debug=`com.pisces312.todogit.debug`、release=`com.pisces312.todogit`，versionName=15.14 / versionCode=151400 |
| `aapt2 dump resources … string/opentasks_authority` | debug=`com.pisces312.todogit.debug.opentasks`、release=`com.pisces312.todogit.opentasks` |
| `apksigner verify --print-certs`（release） | V2 签名有效，`CN=pisces312` |
| `mapping.txt` 中 `org.eclipse.jgit` | 31530 行命中，keep 规则生效 |
| 冲突标记残留扫描 | 无 |

## 7. 遗留风险

1. **真机功能未验证**：按约定第 6 节，编译/整包通过不等于功能正确。Git 同步往返、
   设置导入导出、旧备份导入、EteSync 登录与双向同步仍需真机确认（尤其 bundled sqlite
   全版本启用后的迁移路径）。
2. **iOS / desktop 测试未在本机跑**：Windows 无法跑 iosTest；`composeApp:desktopTest`
   只做了编译验证，CI 会跑完整套件（fork 的 `fork-check.yml` 调用上游 `check.yml`）。
   CI 首次运行需关注新增的 `googleplay` 覆盖率 job。
3. **15.14 是 beta**（tag `15.14-beta01`）：fork 直接带入 15.14 / 151400，未 bump、
   未出包；正式发版时按 `MAJOR.MINOR.PATCH.FORK_INC` + 偶数 `VERSION_CODE` 规则另定。
4. **新增实验性 AGP 开关**：`android.experimental.enableTestFixturesKotlinSupport=true`
   本机编译有 warning 但不失败；后续 Gradle / AGP 升级需复核。
5. **`deps_*.txt` 为上游快照**：自动取上游后不含 fork 的 JGit / jsch 三行，属已知文档性缺失。
