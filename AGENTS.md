# AGENTS.md

本文件是 AI 代理在本仓库工作时的入口（原 `CLAUDE.md` 已并入）。
**这里只放入口和硬规则；具体做法见下方索引，不要只读这里就动手。**

## 仓库

`pisces312/TodoGit` —— 已独立化为 **TodoGit**（原 Tasks.org fork，上游 `tasks/tasks`）。
fork 定制：Git 同步（JGit + mwiede jsch）、设置导出/导入、debug 红图标与 `.debug` 包名、
ABI splits、环境变量签名。**2026-11-21 决策：不再接收上游修改，改为独立项目、问题用 AI 自修复**；
改名/改包名/去账户功能的方案见 `D:\workspace\design\TodoGit\todogit-independent-plan.md`，
独立化改动在 `todogit-independent` 分支实现，随后合入 `main`。
构建和测试在本机运行。正式版通过 `./build.sh` 生成签名 APK，再随对应 Git 标签发布到 GitHub Releases。

**私有文档目录**：本项目设计/方案/调研等私有文档统一存放 `D:\workspace\design\TodoGit\`
（与其他项目一致，按项目名建目录），不放进本仓库。

## 常用命令

```bash
./build.sh                                          # 正式版：release generic arm64-v8a（默认）
./gradlew :app:compileGenericDebugKotlin -PbuildAbi=arm64-v8a   # 编译校验（快）
./gradlew :app:testGenericDebugUnitTest             # 单元测试
./gradlew :app:lintGenericDebug -PbuildAbi=arm64-v8a   # Lint（app/lint.xml）
```

`build.sh` 在 Windows 上必须用 Git Bash（`D:\dev\git\bin\bash.exe`），不能用 WSL 的 bash。
完整命令、签名、JDK、ABI、模拟器跑仪器测试见 [`docs/build-and-environment.md`](docs/build-and-environment.md)。

**模拟器直接装 arm64 包，不要为模拟器另建 x86_64**：本机 AVD（`pixel6`）虽是
`abi.type=x86_64`（android-34 google_apis），但 API 30+ 镜像自带 ARM 转译，
`adb install app/build/outputs/apk/generic/debug/app-generic-arm64-v8a-debug.apk` 可直接运行。
这样上机验证的就是交付用的同一份产物，不必多跑一次构建。

## 硬规则

1. **只 commit，不 push**；push 需用户显式确认。
2. 破坏性操作（删除分支、`reset --hard`、批量改文件）先说明再执行。
3. 正式版只构建 `generic` + `arm64-v8a`（`./build.sh` 默认），不要构建其它 flavor / ABI。
4. **不再合并上游**（2026-11-21 决策）：不执行 `git merge upstream/main`，问题在本仓库用 AI 定位修复。
   历史合并约定见 [`docs/upstream-merge-conventions.md`](docs/upstream-merge-conventions.md)，仅作归档。
5. 禁止把密钥、口令、keystore 内容写入仓库。
6. debug 包名的三处契约（`opentasks_authority`、kmp 的 `APPLICATION_ID`、红图标与权限移除）
   丢一处就会让 debug 包访问正式版的 provider 或让 Content Provider API 静默失效，
   见 [`docs/architecture.md`](docs/architecture.md) 的"debug 变体的包名契约"一节。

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
| Git 同步设计 | [`docs/git-sync-design.md`](docs/git-sync-design.md) |
| **Git 同步 v2 方案（下拉刷新接线/一任务一文件/冲突处理/历史压缩）** | `D:\workspace\design\TodoGit\git-sync-v2-plan.md`（仓库外，2026-12-26） |
| 设置导入导出设计 | [`docs/settings-export-import-design.md`](docs/settings-export-import-design.md) |
| 标题原地编辑 / 子任务标题原地编辑 | [`docs/inline-task-title-editing-design.md`](docs/inline-task-title-editing-design.md) |
| 列表页快捷添加子任务入口 | [`docs/subtask-quick-add-design.md`](docs/subtask-quick-add-design.md) |
