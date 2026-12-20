# TodoGit

**English** · [简体中文](README.zh-CN.md)

TodoGit is a free, open-source task manager for Android. Your tasks live on your device
and are available offline without signing in. Use Git sync to keep a versioned copy
in a repository you choose.

Download the signed APK from [GitHub Releases](https://github.com/pisces312/TodoGit/releases).
It supports Android 8.0 and later on ARM64 devices.

## Added in TodoGit

- **Git sync.** Send readable JSON task snapshots to your own Git remote over SSH.
  Each commit records what changed. Open **Settings → Backups → Git Sync** to configure it.
- **Inline editing.** Edit task and subtask titles where they appear. Use the arrow
  at the end of a task row to open its details.
- **Faster subtask management.** Add subtasks directly from the list and delete all
  completed subtasks for a task in one action.
- **Per-list defaults.** Choose the default priority for new tasks in each list.
- **Portable settings.** Export and import app settings separately from task backups.

TodoGit also includes task lists, recurring tasks, reminders, tags, filters, and home-screen widgets.

## Data and accounts

TodoGit has no app account, paid tier, or telemetry. Git sync uses the SSH key and remote
you configure. Maps and address lookup use online services, including OpenStreetMap and
the Tasks.org Nominatim endpoint.
The release build also supports system-managed backups when Android backup is enabled.

## Build

```bash
./build.sh              # release, generic flavor, arm64-v8a (default)
```

Release builds are signed via environment variables; see
[`docs/build-and-environment.md`](docs/build-and-environment.md). Requires Android SDK
and JDK (see docs for exact versions).

## Moving from Tasks.org

TodoGit (`com.pisces312.todogit`) installs alongside Tasks.org (`org.tasks`). To move
local tasks, export a JSON backup in the old app and restore it in TodoGit.
Cloud accounts from the old app cannot sync in TodoGit.

## Upstream and license

TodoGit is an independently maintained fork of [Tasks.org](https://github.com/tasks/tasks)
by [pisces312](https://github.com/pisces312), licensed under GPL-3.0. The original source
is copyright of its respective authors. See [LICENSE](LICENSE) and [NOTICE](NOTICE)
for the license and attribution. Both are also available offline under **Settings → About**.
