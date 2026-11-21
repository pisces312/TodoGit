# 详情页删除所有已完成子任务

fork 定制：任务详情页右上角提供按钮，一键删除当前任务下所有已完成的子任务。上游无此功能。

## 生效实现（2026-11-21）

详情页 = `TaskEditFragment`（Fragment 壳）→ **`app` 模块内**的 `org/tasks/compose/edit/TaskEditScreen.kt`（Compose）。
不是 `composeApp` 里那份同名文件（那是 desktop / iOS，不在 APK 里）。右上角按钮即
`TaskEditScreen.kt` 中 `TopAppBar.actions`，本功能为其中新增的 `IconButton`。

## 交互

- 按钮：右上角 `delete_sweep` 图标（`TasksIcons.DELETE_SWEEP`），位于"删除任务"按钮左侧。
- 显示条件：`!viewState.isNew && !isReadOnly`（与其它 action 一致，只读任务整个 `actions` 提前 return）。
- 点击弹确认框（`ConfirmDialog`），文案说明会连带删除下级任务且不可撤销；确认/取消复用 `ok` / `cancel`。
- "始终显示"：不做"仅当存在已完成子任务时才显示"的按需判断，避免引入异步计数状态。

## 删除语义

三项均取推荐值：

1. **删除范围：含所有层级子孙**。`TaskEditViewModel.deleteCompletedSubtasks()` 用
   `TaskDao.getChildren(task.id)`（递归 CTE，已过滤 `deleted`）取当前任务全部后代，
   `fetch` 后按 `isCompleted` 过滤，得到所有已完成子任务 id，交给
   `taskDeleter.markDeleted(ids)`。后者内部再次展开这些 id 的子孙并过滤 `readOnly`，
   因此"已完成子任务 + 其未完成后代"一并删除，与上游 clear-completed 语义一致。
2. **弹窗确认**：不可省，删除触发软删除与同步、不可撤销。
3. **按钮常显**：见上。

未保存的新建子任务在 `viewState.newSubtasks` 内存态、默认未完成，不进入查询，不受影响。

## 改动文件

| 文件 | 改动 |
|---|---|
| `app/.../ui/TaskEditViewModel.kt` | 新增 `suspend fun deleteCompletedSubtasks()` |
| `app/.../activity/TaskEditFragment.kt` | 向 `TaskEditScreen` 传 `deleteCompletedSubtasks` 回调 |
| `app/.../compose/edit/TaskEditScreen.kt` | 右上角按钮 + 确认状态/弹窗 + 回调参数 |
| `kmp/.../themes/TasksIcons.kt` | 新增 `DELETE_SWEEP` 常量（字体已含 `delete_sweep` 字形） |
| `kmp/.../composeResources/values{,-zh-rCN}/strings.xml` | 按钮与确认框文案（en + zh-rCN） |

## 验证

- `./gradlew :app:compileGenericDebugKotlin -PbuildAbi=arm64-v8a`
- 上机：进入某个含已完成子任务（可嵌套）的任务详情 → 点右上角扫帚 → 确认 → 子任务列表刷新、
  已完成项及其后代消失；取消则无变化；只读任务与新建任务不显示该按钮。
