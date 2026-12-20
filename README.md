# TodoGit

A local-first to-do list app with Git sync. No cloud accounts, no subscriptions, no telemetry.

TodoGit is a modified version of [Tasks.org](https://tasks.org) (GPL-3.0), forked and
independently maintained by pisces312 since 2026-11-21. Changes include renaming, a new
application ID, removal of cloud account / subscription / sync features, and removal of
Firebase and OAuth integrations. See [NOTICE](NOTICE) for details.

## Features

- Local task lists, subtasks, reminders, recurring tasks, filters and widgets
- Git-based backup and sync (JGit + jsch)
- Settings export / import
- Works fully offline; no account required

## Build

```bash
./build.sh              # release, generic flavor, arm64-v8a (default)
```

Release builds are signed via environment variables; see
[`docs/build-and-environment.md`](docs/build-and-environment.md). Requires Android SDK
and JDK (see docs for exact versions).

## License

TodoGit is licensed under GPL-3.0. The original Tasks.org source is copyright of its
respective authors; see [LICENSE](LICENSE) for the full text and [NOTICE](NOTICE) for
modification notices.

This is an independent fork and is not affiliated with or endorsed by Tasks.org.
Do not use the Tasks.org name, logo or trademarks to promote this build.
