# TodoGit

**English** · [简体中文](README.zh-CN.md)

TodoGit is a free, open-source, local-first task manager for Android. Your tasks live in
local lists on your device and work offline without signing in. **Git sync** is the flagship
feature: it keeps a versioned, readable JSON copy in a Git repository you choose over SSH.

Download the signed APK from [GitHub Releases](https://github.com/pisces312/TodoGit/releases).
It supports Android 8.0 (API 26) and later on ARM64 (`arm64-v8a`) devices.

## Added in TodoGit

- **Git sync over SSH.** Sync tasks, lists, and tags to your own Git remote with per-entity
  JSON files, incremental working-tree mirroring, manual conflict resolution, and detailed
  sync logs. See [Git sync](#git-sync) below.
- **Inline editing.** Edit task and subtask titles where they appear. Use the arrow at the end
  of a task row to open its details.
- **Faster subtask management.** Add subtasks directly from the list and delete all completed
  subtasks for a task in one action from its detail screen.
- **Per-list defaults.** Choose the default priority for new tasks in each list.
- **Portable settings.** Export and import app settings separately from task backups.
- **Two-stage phone drawer.** On phones in portrait orientation, swipe from either screen edge
  to open a quick list panel, then tap **Manage task lists** at the bottom to open the full
  navigation drawer. Back from the full drawer returns straight to your tasks.

TodoGit also includes local task lists, recurring tasks, reminders (including location/geofence
reminders), tags, filters, and home-screen widgets.

## Git sync

Git sync is the only sync service in TodoGit, and its settings page is the **first entry in
Settings → Git Sync**.

### Setup

1. Turn on Git sync and enter an **SSH** repository URL (for example
   `git@github.com:you/todogit-data.git` or `ssh://git@...`), the branch (default `main`),
   and the commit author name and email.
2. Import your SSH **private key** through the system file picker. It is stored in app-private
   storage and never uploaded to the app server (there is no app server).
3. Tap **Sync now**, or pull down to refresh the task list. On first sync to a branch with
   existing data, TodoGit reconciles your local database and the remote branch by UUID first.

### How it works

- **Readable repository layout (format v2).** One JSON file per entity, UTF-8, deterministic
  ordering and 2-space indentation for clean diffs:
  - `tasks/<uuid>.json` — self-contained task data (fields, list/parent UUIDs, alarms, geofences,
    tags, comments, attachment metadata, etc.)
  - `lists/<uuid>.json` — task lists
  - `tags/<uuid>.json` — tag definitions
  - `places/`, `accounts/` — places and local account definition
  - `meta/` — `manifest.json`, saved filters, per-list metadata, and attachment link records

  The legacy monolithic `tasks.json` is not used and is removed when found. Attachment
  **metadata** is synced, but attachment **binary file contents are not**.
- **Local edits stay local until sync.** Everyday task edits write to the local Room database
  and mirror incrementally to the repository's working files without creating commits or using
  the network.
- **When Git sync runs:**
  - **Pull to refresh** on the task list queues a background `GitSyncWorker` job (network-aware).
  - **Sync now** in **Settings → Git Sync** runs immediately with a step-by-step progress bar.
  - When Git sync is enabled, **metadata changes** (such as creating, renaming, or deleting tags,
    or editing drawer settings) also queue a debounced background sync. Normal task edits do not.
- **Merge and conflict safety.**
  - Sync commits your local working-tree changes first, merges with the remote (`main` or your
    chosen branch), writes merged changes back to the local database in a single recoverable
    transaction, and only pushes after verifying the remote is an ancestor.
  - Merge conflicts are resolved **manually per item** (keep local / keep remote / abort merge)
    on the conflict screen.
  - If you edit a task on this device while a sync is merging, TodoGit **pauses the batch
    write-back** and asks which version to keep instead of silently overwriting your edits.
  - Identities are **UUID-based**, never matched by title or list name, and task UUIDs stay fixed
    for life.
- **Progress and logs.** The bottom sync bar shows expandable, copyable logs. On success it
  auto-dismisses after 3 seconds once collapsed; on failure it opens the log details and stays
  visible until you close it.
- **Rebuild workspace and sync.** In **Settings → Git Sync**, re-exports working files from the
  local database on your chosen branch and runs a normal commit/merge/push. It preserves Git
  history and your local database and never force-pushes.

> **Security and storage notes:** Git sync currently authenticates with an **unencrypted
> (passphrase-less) SSH private key** and uses `StrictHostKeyChecking=no`. Consider creating a
> dedicated key with access limited to your sync repository. The Git working tree
> (`filesDir/git-sync/`) and SSH key (`filesDir/ssh/`) live in internal app storage — **push before
> uninstalling**, since uninstalling removes them.

## Lists, tags, and local data

- **Local lists only.** CalDAV, Google Tasks, Microsoft To Do, Etebase, and OpenTasks cloud
  accounts and sync have been removed, along with paid subscriptions and non-Android targets.
  TodoGit works without any account and has no telemetry or paid tier.
- **List names can repeat.** A list's identity is its UUID; names only need to be non-empty.
  Renaming a list updates the same list on your other devices after sync. If two devices create
  lists with the same name while offline, they sync as two separate lists rather than merging.
- **Deleting a list keeps its tasks.** Deleting a list moves its tasks to **My Tasks** instead of
  deleting them, both locally and when a list deletion syncs from another device.
- **Tag names must be unique.** Tags are also matched across devices by UUID, not by name.
- **Backups vs. sync vs. settings:**

  | Feature | Where | What it does |
  |---|---|---|
  | **Git sync** | **Settings → Git Sync** | Continuous, versioned multi-device sync through your Git repository over SSH |
  | **Local backup** | **Settings → Local backup** | Local JSON task backups to a folder you choose (**Backup now**, **Import backup**, **Automatic backups**); also used to restore backups from other devices or Tasks.org |
  | **Settings export / import** | **Settings → Local backup → Export settings / Import settings** | Exports app preferences separately from task data. Includes Git repo URL/branch/author preferences, but **never exports the SSH private key**, backup folder path, or local databases |

- **Online services used by optional features.** Maps and reverse address lookup use
  OpenStreetMap services (map tiles and `nominatim.openstreetmap.org`). These are only contacted
  when you use map/location features. Android system-managed app backup (`allowBackup`) is also
  enabled by the system when you allow it in Android settings.

## Build

```bash
./build.sh              # release, generic flavor, arm64-v8a (default) -> TodoGit-generic-arm64-v8a-release.apk
```

Release builds are signed via environment variables (`KEY_STORE_LOCATION`, `KEY_ALIAS`,
`KEY_STORE_PASSWORD`, `KEY_PASSWORD`); never commit secrets to the repository. See
[`docs/build-and-environment.md`](docs/build-and-environment.md) for Android SDK, JDK 25,
signing, unit tests, and lint commands.

Version numbers live in `version.properties` (`VERSION_NAME` / `VERSION_CODE`) and are only
bumped when cutting a release.

## Moving from Tasks.org

TodoGit (`com.pisces312.todogit`) installs alongside Tasks.org (`org.tasks`).

1. In Tasks.org, export a **JSON backup** to a file.
2. In TodoGit, open **Settings → Local backup → Import backup** and select that file.
   To copy app preferences as well, use **Export settings** in the old TodoGit install and
   **Import settings** here (re-select the backup directory and SSH key afterwards).

Because TodoGit no longer has cloud accounts, cloud tasks in Tasks.org (CalDAV, Google Tasks,
etc.) must first be exported to a JSON file or synced through another TodoGit device using Git.

## Upstream and license

TodoGit is an independently maintained fork of [Tasks.org](https://github.com/tasks/tasks)
by [pisces312](https://github.com/pisces312), licensed under GPL-3.0. The original source
is copyright of its respective authors. See [LICENSE](LICENSE) and [NOTICE](NOTICE)
for the license and attribution. GPL-3.0, copyright/modification notices, and Git sync
dependency licenses are also bundled for offline viewing under **Settings → About**.
