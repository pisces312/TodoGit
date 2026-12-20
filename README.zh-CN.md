# TodoGit

[English](README.md) · **简体中文**

TodoGit 是一款免费开源的 Android 任务管理工具。任务保存在设备上，无需登录即可离线使用。通过 Git 同步，可以在自己选择的仓库里保留任务的版本记录。

请从 [GitHub Releases](https://github.com/pisces312/TodoGit/releases) 下载已签名的 APK。支持 Android 8.0 及以上的 ARM64 设备。

## TodoGit 的新增与改进

- **Git 同步。** 通过 SSH 将可读的 JSON 任务快照提交到自己的 Git 仓库，每次提交都会记录变更。可在 **设置 → 备份 → Git Sync** 中配置。
- **原地编辑。** 直接编辑任务和子任务的标题，点击任务行尾的箭头即可打开详情。
- **子任务快捷管理。** 在列表里直接添加子任务，也可以一次删除某项任务的所有已完成子任务。
- **清单默认优先级。** 可为每个清单单独设置新任务的默认优先级。
- **设置导入导出。** 应用设置可以单独导出和导入，与任务备份分开。

TodoGit 也支持任务清单、重复任务、提醒、标签、筛选器和桌面小组件。

## 数据与账号

TodoGit 无需注册应用账号，无付费档位，也不收集遥测数据。Git 同步使用你配置的 SSH 密钥和远程仓库。地图和地址查询会使用 OpenStreetMap、Tasks.org 的 Nominatim 等在线服务。

启用 Android 备份时，正式版也支持由系统管理的备份。

## 构建

```bash
./build.sh              # 默认构建 generic 变体的 arm64-v8a 正式包
```

正式包通过环境变量提供签名配置。构建所需的 Android SDK、JDK 版本和签名配置见[构建与环境](docs/build-and-environment.md)。

## 从 Tasks.org 迁移

TodoGit（`com.pisces312.todogit`）可与 Tasks.org（`org.tasks`）共存。迁移本地任务时，请先在旧应用中导出 JSON 备份，再在 TodoGit 中恢复。旧应用中的云账号无法在 TodoGit 中同步。

## 上游与许可

TodoGit 由 [pisces312](https://github.com/pisces312) 从 [Tasks.org](https://github.com/tasks/tasks) 分叉并独立维护，采用 GPL-3.0 许可。原始源码的版权归各自作者所有。完整许可和署名见 [LICENSE](LICENSE) 与 [NOTICE](NOTICE)，也可以在 **设置 → 关于** 中离线查看。
