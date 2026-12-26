package com.pisces312.todogit.backup

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eclipse.jgit.api.CreateBranchCommand
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.api.MergeResult
import org.eclipse.jgit.api.ResetCommand
import org.eclipse.jgit.api.errors.TransportException
import org.eclipse.jgit.dircache.DirCacheEntry
import org.eclipse.jgit.lib.Ref
import org.eclipse.jgit.merge.MergeStrategy
import org.eclipse.jgit.revwalk.RevWalk
import org.eclipse.jgit.transport.RefSpec
import org.eclipse.jgit.transport.RemoteRefUpdate
import org.eclipse.jgit.diff.DiffEntry
import org.eclipse.jgit.lib.Constants
import org.eclipse.jgit.lib.ObjectId
import org.eclipse.jgit.treewalk.CanonicalTreeParser
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import com.pisces312.todogit.R
import com.pisces312.todogit.broadcast.RefreshBroadcaster
import com.pisces312.todogit.preferences.Preferences
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

sealed class GitSyncResult {
    data class Success(val taskCount: Int) : GitSyncResult()
    data class NoChanges(val taskCount: Int) : GitSyncResult()
    data class Conflicts(val conflictCount: Int) : GitSyncResult()
    data class Error(val message: String, val exception: Throwable? = null) : GitSyncResult()
}

@Singleton
class GitSyncManager @Inject constructor(
    private val sshKeyManager: SshKeyManager,
    private val preferences: Preferences,
    private val conflictStore: GitConflictStore,
    private val gitTaskImporter: GitTaskImporter,
    private val gitSyncEvents: GitSyncEvents,
    private val gitWorkingTreeMirror: GitWorkingTreeMirror,
    private val gitRepoLock: GitRepoLock,
    private val refreshBroadcaster: RefreshBroadcaster,
    @ApplicationContext private val context: Context,
) {
    private val repoDir = File(context.filesDir, GIT_SYNC_DIR)

    private fun tag() = Timber.tag("GitSyncManager")

    /** Root of the local clone; v2 layout stores one JSON file per entity under it. */
    val repoDirectory: File
        get() = repoDir

    val isRepoInitialized: Boolean
        get() = File(repoDir, ".git").exists()

    /**
     * Clone the remote repository or open the existing local clone.
     */
    private suspend fun initOrCloneRepo(onStep: (GitSyncStep) -> Unit = {}): GitSyncResult = withContext(Dispatchers.IO) {
        val repoUrl = getRepoUrl()
        if (repoUrl.isBlank()) {
            return@withContext GitSyncResult.Error("Git repository URL not configured")
        }
        if (!sshKeyManager.hasKey) {
            return@withContext GitSyncResult.Error("SSH key not configured")
        }

        if (isRepoInitialized) {
            // Verify the remote URL matches
            try {
                Git.open(repoDir).use { git ->
                    val storedUrl = git.repository.config.getString("remote", "origin", "url")
                    if (storedUrl != repoUrl) {
                        // URL changed, update it
                        git.remoteSetUrl()
                            .setRemoteName("origin")
                            .setRemoteUri(org.eclipse.jgit.transport.URIish(repoUrl))
                            .call()
                        tag().i("Updated remote URL from $storedUrl to $repoUrl")
                    }
                }
                return@withContext GitSyncResult.Success(0)
            } catch (e: Exception) {
                tag().w(e, "Failed to open existing repo, will re-clone")
                repoDir.deleteRecursively()
            }
        }

        // Clone the repository; if the configured branch does not exist on the remote yet,
        // fall back to cloning the remote's default branch and let checkoutBranch create the target.
        onStep(GitSyncStep.CLONING)
        val branchName = getBranchName()
        try {
            cloneInto(repoUrl, branchName)
            tag().i("Cloned repository from $repoUrl (branch=$branchName)")
            GitSyncResult.Success(0)
        } catch (e: Exception) {
            tag().w("Clone of branch '$branchName' failed (${e.localizedMessage}), retrying remote default branch")
            repoDir.deleteRecursively()
            try {
                cloneInto(repoUrl, branch = null)
                tag().i("Cloned remote default branch from $repoUrl; target branch $branchName will be created from HEAD")
                GitSyncResult.Success(0)
            } catch (e2: Exception) {
                tag().e(e2, "Clone failed")
                repoDir.deleteRecursively()
                GitSyncResult.Error("Clone failed: ${e2.localizedMessage ?: e2.message}", e2)
            }
        }
    }

    private fun cloneInto(repoUrl: String, branch: String?) {
        val cmd = Git.cloneRepository()
            .setURI(repoUrl)
            .setDirectory(repoDir)
            .setTransportConfigCallback(GitTransportCallback(sshKeyManager.keyPath))
        if (branch != null) cmd.setBranch(branch)
        cmd.call().close()
    }

    /** Publish an immediate "queued" progress snapshot when the user pulls to refresh. */
    fun notifySyncQueued() {
        GitSyncLogCollector.clear()
        tag().i("Sync requested, waiting for worker to start…")
        val plan = buildList {
            if (!isRepoInitialized) add(GitSyncStep.CLONING)
            add(GitSyncStep.PULLING)
            add(GitSyncStep.EXPORTING)
            add(GitSyncStep.COMMITTING)
            add(GitSyncStep.PUSHING)
        }
        synchronized(progressLock) {
            stepStates.clear()
            stepStates.addAll(plan.map { GitSyncStepState(it, StepStatus.PENDING) })
            currentStepIndex = -1
            reportProgressLocked(finished = false)
        }
    }

    /**
     * Perform git sync. Local DB changes are continuously mirrored into the working tree files by
     * [GitWorkingTreeMirror]; when sync is triggered we simply commit current working-tree changes,
     * merge with remote (native 3-way git merge), apply changed files from the merge into local DB,
     * and push.
     */
    suspend fun syncToGit(onStep: (GitSyncStep) -> Unit = {}): GitSyncResult =
        runWithPausedMirror { syncToGitLocked(onStep, rebuildWorkspace = false) }

    /**
     * Explicit "重建工作区" action from Git sync settings:
     * 1. Clear old exported data in the local git working tree (Room DB and `.git` history are kept)
     * 2. Re-export all tasks/lists/tags/places/meta from the local database into the clean workspace
     * 3. Commit the resulting file additions/deletions and run the normal merge + DB apply + push flow.
     *
     * Discards unresolved merge-conflict state (the local DB is the source for the rebuilt files).
     */
    suspend fun rebuildWorkspaceAndSync(onStep: (GitSyncStep) -> Unit = {}): GitSyncResult =
        runWithPausedMirror { syncToGitLocked(onStep, rebuildWorkspace = true) }

    private suspend fun runWithPausedMirror(block: suspend () -> GitSyncResult): GitSyncResult {
        gitWorkingTreeMirror.setPaused(true)
        try {
            return gitRepoLock.withLock { block() }
        } finally {
            gitWorkingTreeMirror.setPaused(false)
        }
    }

    /** Runs under [GitRepoLock] with mirror paused. Never call [syncToGit] from inside here. */
    private suspend fun syncToGitLocked(
        onStep: (GitSyncStep) -> Unit,
        rebuildWorkspace: Boolean = false,
    ): GitSyncResult = withContext(Dispatchers.IO) {
        legacyOnStep = onStep
        val repoUrl = getRepoUrl()
        val branchName = getBranchName()
        val hadRepo = isRepoInitialized
        tag().i("=== Git sync started (repo=${maskUrl(repoUrl)}, branch=$branchName) ===")
        beginProgress(buildList {
            if (!hadRepo) add(GitSyncStep.CLONING)
            add(GitSyncStep.PULLING)
            add(GitSyncStep.EXPORTING)
            add(GitSyncStep.COMMITTING)
            add(GitSyncStep.PUSHING)
        })

        if (repoUrl.isBlank()) {
            val msg = "Git repository URL not configured"
            tag().e("Sync aborted: $msg")
            stepFail(msg)
            return@withContext GitSyncResult.Error(msg)
        }
        if (!sshKeyManager.hasKey) {
            val msg = "SSH key not configured"
            tag().e("Sync aborted: $msg")
            stepFail(msg)
            return@withContext GitSyncResult.Error(msg)
        }
        if (conflictStore.hasConflicts && !rebuildWorkspace) {
            val count = conflictStore.conflicts.size
            val msg = context.getString(R.string.git_sync_conflicts, count)
            tag().w("Sync paused: $count unresolved conflicts pending; resolve or abort them first")
            stepFail(msg)
            return@withContext GitSyncResult.Conflicts(count)
        }
        val authorName = getAuthorName()
        val authorEmail = getAuthorEmail()
        if (authorName.isBlank() || authorEmail.isBlank()) {
            val message = "Git author name and email must be configured"
            tag().e("Sync aborted: $message")
            stepFail(message)
            return@withContext GitSyncResult.Error(message)
        }

        var justCloned = false
        // Must snapshot before pre-merge flushUnderLock(), which writes the ledger file and flips this flag.
        val hadPersistedLedger = gitWorkingTreeMirror.hasPersistedLedger
        if (!isRepoInitialized) {
            tag().i("Repo not initialized, cloning")
            stepBegin(GitSyncStep.CLONING)
            val initResult = initOrCloneRepo {}
            if (initResult is GitSyncResult.Error) {
                stepFail(initResult.message)
                return@withContext initResult
            }
            justCloned = true
            gitWorkingTreeMirror.clearCaches()
            stepSuccess("cloned")
        } else {
            // Ensure stored remote URL matches current setting if user edited it
            try {
                initOrCloneRepo {}
            } catch (e: Exception) {
                tag().w(e, "Failed to verify remote URL config")
            }
        }

        try {
            val (pushedNewCommits, taskCount) = Git.open(repoDir).use { git ->
                val targetRef = "refs/heads/$branchName"

                // Clean stale merge lock left by a killed process (or any in-progress merge when rebuilding workspace).
                if (rebuildWorkspace || File(git.repository.directory, Constants.MERGE_HEAD).exists()) {
                    tag().w("Resetting in-progress/stale merge state to HEAD (local DB and prior commits untouched)")
                    git.reset().setMode(ResetCommand.ResetType.HARD).setRef("HEAD").call()
                    if (rebuildWorkspace) {
                        conflictStore.clear()
                    }
                    gitWorkingTreeMirror.clearCaches()
                }

                // 1. Pull (commit local working-tree modifications first, then native fetch + merge)
                stepBegin(GitSyncStep.PULLING)

                if (rebuildWorkspace) {
                    if (git.repository.fullBranch != targetRef) {
                        checkoutBranch(git)
                    }
                    // Wipe old non-hidden exported data and re-export everything from Room DB
                    gitWorkingTreeMirror.rebuildWorkspaceUnderLock(repoDir)
                    commitWorkingTreeIfNeeded(git, authorName, authorEmail, null)
                } else {
                    // Align working tree files with current DB edits before committing (never touches remote-only files)
                    gitWorkingTreeMirror.flushUnderLock()

                    if (git.repository.fullBranch != targetRef) {
                        // Commit dirty working tree on current branch first so branch checkout cannot conflict
                        commitWorkingTreeIfNeeded(git, authorName, authorEmail, "sync: local changes before branch switch")
                        checkoutBranch(git)
                        gitWorkingTreeMirror.flushUnderLock()
                        commitWorkingTreeIfNeeded(git, authorName, authorEmail, null)
                    } else {
                        commitWorkingTreeIfNeeded(git, authorName, authorEmail, null)
                    }
                }

                val preMergeHead = git.repository.resolve("HEAD")?.name
                tag().i("Local HEAD before merge: ${preMergeHead?.take(7) ?: "unborn"}")

                when (val outcome = mergeRemote(git)) {
                    is MergeOutcome.Conflicting -> {
                        conflictStore.save(preMergeHead, outcome.conflicts)
                        tag().w("Merge produced ${outcome.conflicts.size} conflicts, sync paused for manual resolution")
                        stepFail(context.getString(R.string.git_sync_conflicts, outcome.conflicts.size))
                        return@withContext GitSyncResult.Conflicts(outcome.conflicts.size)
                    }
                    is MergeOutcome.Failed -> {
                        tag().e("Pull/merge failed: ${outcome.message}. Push skipped to avoid diverging.")
                        stepFail(outcome.message)
                        return@withContext GitSyncResult.Error("Pull failed: ${outcome.message}")
                    }
                    else -> {
                        val postHead = git.repository.resolve("HEAD")
                        tag().i("Pull merge complete ($outcome), HEAD=${postHead?.abbreviate(7)?.name()}")

                        // 2. Apply changed files from this merge into local Room DB so UI sees remote changes
                        val forceInitialReconcile = !rebuildWorkspace && (justCloned || !hadPersistedLedger)
                        val applySummary = applyMergedFilesToDb(git, preMergeHead, forceInitialReconcile)
                        refreshBroadcaster.broadcastRefresh()
                        stepSuccess(applySummary)
                    }
                }

                // 3. Exporting = incremental reconciliation of working tree with (post-import) DB
                stepBegin(GitSyncStep.EXPORTING)
                cleanupLegacyTagFiles()
                val stats = gitWorkingTreeMirror.flushUnderLock()
                tag().i(
                    "Incremental file sync: ${stats.written} file(s) written, ${stats.deleted} removed, " +
                        "${stats.taskCount} tasks total"
                )
                stepSuccess("${stats.taskCount} tasks")

                // 4. Commit any remaining working tree changes
                stepBegin(GitSyncStep.COMMITTING)
                stageAll(git)
                val status = git.status().call()
                val hasWorkingTreeChanges = status.hasUncommittedChanges()
                tag().i(
                    "git status: added=${status.added.size} changed=${status.changed.size} " +
                        "removed=${status.removed.size} modified=${status.modified.size} " +
                        "missing=${status.missing.size} untracked=${status.untracked.size}, hasChanges=$hasWorkingTreeChanges"
                )
                if (hasWorkingTreeChanges) {
                    val commitMessage = buildCommitMessage(stats.taskCount)
                    val commit = git.commit()
                        .setCommitter(authorName, authorEmail)
                        .setAuthor(authorName, authorEmail)
                        .setMessage(commitMessage)
                        .call()
                    val shortSha = commit.name.take(7)
                    tag().i("Committed $shortSha: $commitMessage")
                    stepSuccess(shortSha)
                } else {
                    tag().i("No changes to commit (index matches HEAD)")
                    stepSkip("no changes")
                }

                // 5. Push (verify ancestry and per-ref push status; JGit does not throw on rejection)
                stepBegin(GitSyncStep.PUSHING)
                val localHead = git.repository.resolve("HEAD")
                val remoteTrackingBeforePush = git.repository.findRef("refs/remotes/origin/$branchName")?.objectId
                val remoteTrackingRef = git.repository.findRef("refs/remotes/origin/$branchName")
                if (remoteTrackingRef != null && localHead != null) {
                    RevWalk(git.repository).use { walk ->
                        val isFastForward = walk.isMergedInto(
                            walk.parseCommit(remoteTrackingRef.objectId),
                            walk.parseCommit(localHead),
                        )
                        tag().i("Ancestry check before push: origin/$branchName is ancestor of local HEAD = $isFastForward")
                        if (!isFastForward) {
                            val msg = "Local branch does not contain origin/$branchName HEAD; push skipped"
                            stepFail(msg)
                            return@withContext GitSyncResult.Error(msg)
                        }
                    }
                }

                val pushRefSpec = RefSpec("refs/heads/$branchName:refs/heads/$branchName")
                tag().i("Pushing refs/heads/$branchName to origin…")
                val pushResults = try {
                    git.push()
                        .setRemote("origin")
                        .setRefSpecs(pushRefSpec)
                        .setTransportConfigCallback(GitTransportCallback(sshKeyManager.keyPath))
                        .call()
                } catch (e: Exception) {
                    tag().e(e, "Push threw exception")
                    stepFail(e.localizedMessage ?: e.toString())
                    return@withContext GitSyncResult.Error("Push failed: ${e.localizedMessage ?: e.message}", e)
                }

                val failures = mutableListOf<String>()
                var sawUpdate = false
                pushResults.forEach { pr ->
                    pr.remoteUpdates.forEach { u ->
                        sawUpdate = true
                        val msgSuffix = u.message?.let { " ($it)" } ?: ""
                        if (u.status == RemoteRefUpdate.Status.OK || u.status == RemoteRefUpdate.Status.UP_TO_DATE) {
                            tag().i("Push ref ${u.remoteName}: ${u.status}$msgSuffix")
                        } else {
                            tag().e("Push ref ${u.remoteName} rejected: ${u.status}$msgSuffix")
                            failures += "${u.status}$msgSuffix"
                        }
                    }
                }
                if (failures.isNotEmpty()) {
                    val msg = "Push rejected by remote: ${failures.joinToString("; ")}"
                    stepFail(msg)
                    return@withContext GitSyncResult.Error(msg)
                }
                if (!sawUpdate) {
                    val remoteSha = git.lsRemote()
                        .setRemote("origin")
                        .setHeads(true)
                        .setTransportConfigCallback(GitTransportCallback(sshKeyManager.keyPath))
                        .call()
                        .firstOrNull { it.name == "refs/heads/$branchName" }
                        ?.objectId?.name
                    val expectedSha = localHead?.name
                    tag().i("Push returned no ref report; lsRemote sha=$remoteSha expected=$expectedSha")
                    if (expectedSha != null && remoteSha != expectedSha) {
                        val msg = "Push could not be verified on remote (remote sha=$remoteSha, local=$expectedSha)"
                        stepFail(msg)
                        return@withContext GitSyncResult.Error(msg)
                    }
                }
                tag().i("Push succeeded on origin/$branchName")
                stepSuccess("origin/$branchName")

                val didPushCommits = localHead != null && localHead.name != remoteTrackingBeforePush?.name
                didPushCommits to stats.taskCount
            }

            preferences.setLong(R.string.p_git_sync_last, System.currentTimeMillis())
            finishProgress()
            val result = if (pushedNewCommits) {
                GitSyncResult.Success(taskCount)
            } else {
                GitSyncResult.NoChanges(taskCount)
            }
            tag().i("Sync complete: ${if (pushedNewCommits) "$taskCount tasks synced to remote" else "no changes, remote up to date"}")
            result
        } catch (e: TransportException) {
            tag().e(e, "Transport error during sync")
            stepFail(e.localizedMessage)
            GitSyncResult.Error("Sync failed: ${e.localizedMessage}. Check your SSH key.", e)
        } catch (e: Exception) {
            tag().e(e, "Sync failed")
            stepFail(e.localizedMessage ?: e.toString())
            GitSyncResult.Error("Sync failed: ${e.localizedMessage ?: e.message}", e)
        }
    }

    private fun stageAll(git: Git) {
        git.add().addFilepattern(".").setRenormalize(false).call()
        git.add().setUpdate(true).addFilepattern(".").setRenormalize(false).call()
    }

    /** Stage and commit local working tree changes before pulling so nothing is lost by reset/checkout. */
    private fun commitWorkingTreeIfNeeded(
        git: Git,
        authorName: String,
        authorEmail: String,
        message: String?,
    ): Boolean {
        stageAll(git)
        val st = git.status().call()
        if (!st.hasUncommittedChanges()) return false
        val modifiedCount = st.modified.size + st.changed.size + st.added.size
        val removedCount = st.removed.size + st.missing.size
        val msg = message ?: "sync: local edits (+$modifiedCount ~$removedCount files)"
        val commit = git.commit()
            .setCommitter(authorName, authorEmail)
            .setAuthor(authorName, authorEmail)
            .setMessage(msg)
            .call()
        tag().i("Committed local working-tree changes ${commit.name.take(7)}: $msg")
        return true
    }

    /**
     * After a clean git merge, import changed task/list files into local DB:
     * - Files touched by merge (preMergeHead..postMergeHead) are applied directly (git already did 3-way merge).
     * - On first run after clone or app upgrade (no mirror ledger yet), also reconcile existing working-tree
     *   files that are newer or missing in local DB (timestamp check avoids clobbering newer local edits).
     * - Remote file deletions ('D') delete corresponding local rows.
     */
    private suspend fun applyMergedFilesToDb(
        git: Git,
        preMergeHead: String?,
        forceInitialReconcile: Boolean,
    ): String {
        val repo = git.repository
        val postHead = repo.resolve("HEAD")
        val diffs = try {
            computeDiffEntries(git, preMergeHead, postHead)
        } catch (e: Exception) {
            tag().e(e, "Failed to compute merge diff entries")
            emptyList()
        }

        val listUpsertPaths = linkedSetOf<String>()
        val listDeletedUuids = linkedSetOf<String>()
        val tagUpsertPaths = linkedSetOf<String>()
        val tagDeletedUuids = linkedSetOf<String>()
        val taskUpsertPaths = linkedSetOf<String>()
        val taskDeletedUuids = linkedSetOf<String>()

        for (entry in diffs) {
            when (entry.changeType) {
                DiffEntry.ChangeType.DELETE -> {
                    val p = entry.oldPath
                    when {
                        p.startsWith(GitJsonExporter.LISTS_DIR + "/") && p.endsWith(".json") ->
                            listDeletedUuids += pathToFileKey(p, GitJsonExporter.LISTS_DIR)
                        p.startsWith(GitJsonExporter.TAGS_DIR + "/") && p.endsWith(".json") ->
                            tagDeletedUuids += pathToFileKey(p, GitJsonExporter.TAGS_DIR)
                        p.startsWith(GitJsonExporter.TASKS_DIR + "/") && p.endsWith(".json") ->
                            taskDeletedUuids += pathToFileKey(p, GitJsonExporter.TASKS_DIR)
                    }
                }
                else -> {
                    val p = entry.newPath
                    when {
                        p.startsWith(GitJsonExporter.LISTS_DIR + "/") && p.endsWith(".json") ->
                            listUpsertPaths += p
                        p.startsWith(GitJsonExporter.TAGS_DIR + "/") && p.endsWith(".json") ->
                            tagUpsertPaths += p
                        p.startsWith(GitJsonExporter.TASKS_DIR + "/") && p.endsWith(".json") ->
                            taskUpsertPaths += p
                    }
                }
            }
        }

        val needsInitialReconcile = forceInitialReconcile || preMergeHead == null
        val reconcileListPaths = linkedSetOf<String>()
        val reconcileTagPaths = linkedSetOf<String>()
        val reconcileTaskPaths = linkedSetOf<String>()
        if (needsInitialReconcile) {
            collectJsonFiles(repoDir, GitJsonExporter.LISTS_DIR)
                .filter { it !in listUpsertPaths && pathToFileKey(it, GitJsonExporter.LISTS_DIR) !in listDeletedUuids }
                .forEach { reconcileListPaths += it }
            collectJsonFiles(repoDir, GitJsonExporter.TAGS_DIR)
                .filter { it !in tagUpsertPaths && pathToFileKey(it, GitJsonExporter.TAGS_DIR) !in tagDeletedUuids }
                .forEach { reconcileTagPaths += it }
            collectJsonFiles(repoDir, GitJsonExporter.TASKS_DIR)
                .filter { it !in taskUpsertPaths && pathToFileKey(it, GitJsonExporter.TASKS_DIR) !in taskDeletedUuids }
                .forEach { reconcileTaskPaths += it }
        }

        tag().i(
            "Applying pull to DB: diffLists=${listUpsertPaths.size}, diffTags=${tagUpsertPaths.size}, " +
                "diffTasks=${taskUpsertPaths.size}, delLists=${listDeletedUuids.size}, " +
                "delTags=${tagDeletedUuids.size}, delTasks=${taskDeletedUuids.size}, " +
                "reconcileLists=${reconcileListPaths.size}, reconcileTags=${reconcileTagPaths.size}, " +
                "reconcileTasks=${reconcileTaskPaths.size}, initialReconcile=$needsInitialReconcile"
        )

        var appliedLists = 0
        var appliedTasks = 0
        var deletedTasks = 0
        var deletedLists = 0
        val parentLinks = ArrayList<Pair<String, String>>()

        // Order: list upserts -> tag upserts/deletes -> task upserts -> parent links -> task deletes -> list deletes
        // Tags must be applied BEFORE tasks so task tag refs resolve to tagdata rows with exact UUIDs.
        for (path in (listUpsertPaths + reconcileListPaths)) {
            val file = File(repoDir, path)
            if (!file.exists()) continue
            runCatching {
                if (gitTaskImporter.importListFile(file.readText())) appliedLists++
            }.onFailure { tag().e(it, "Failed to import list $path") }
        }

        runCatching {
            val tagContents = (tagUpsertPaths + reconcileTagPaths)
                .map { File(repoDir, it) }
                .filter { it.exists() }
                .map { it.readText() }
            if (tagContents.isNotEmpty()) {
                val count = gitTaskImporter.importTagFiles(tagContents)
                tag().i("Applied $count tag definition upserts from git")
            }
        }.onFailure { tag().e(it, "Failed to import tags from pull") }

        for (uuid in tagDeletedUuids) {
            runCatching {
                gitTaskImporter.deleteTagByUuid(uuid)
            }.onFailure { tag().e(it, "Failed to delete tag $uuid from DB") }
        }

        for (path in taskUpsertPaths) {
            val file = File(repoDir, path)
            if (!file.exists()) continue
            try {
                val text = file.readText()
                val expectedUuid = pathToFileKey(path, GitJsonExporter.TASKS_DIR)
                if (gitTaskImporter.importTaskFile(text, expectedUuid = expectedUuid, skipIfLocalNewer = false)) {
                    appliedTasks++
                }
                extractParentLink(path, text)?.let { parentLinks += it }
            } catch (e: Exception) {
                tag().e(e, "Failed to import task $path")
            }
        }

        for (path in reconcileTaskPaths) {
            val file = File(repoDir, path)
            if (!file.exists()) continue
            try {
                val text = file.readText()
                val expectedUuid = pathToFileKey(path, GitJsonExporter.TASKS_DIR)
                if (gitTaskImporter.importTaskFile(text, expectedUuid = expectedUuid, skipIfLocalNewer = true)) {
                    appliedTasks++
                }
                extractParentLink(path, text)?.let { parentLinks += it }
            } catch (e: Exception) {
                tag().e(e, "Failed to reconcile task $path")
            }
        }

        try {
            gitTaskImporter.applyParentLinks(parentLinks)
        } catch (e: Exception) {
            tag().e(e, "Failed to apply batch parent links")
        }

        for (uuid in taskDeletedUuids) {
            runCatching {
                gitTaskImporter.deleteTaskByUuid(uuid)
                deletedTasks++
            }.onFailure { tag().e(it, "Failed to delete task $uuid from DB") }
        }

        for (uuid in listDeletedUuids) {
            runCatching {
                gitTaskImporter.deleteListByUuid(uuid)
                deletedLists++
            }.onFailure { tag().e(it, "Failed to delete list $uuid from DB") }
        }

        tag().i("Applied pull to DB: tasks +$appliedTasks / -$deletedTasks, lists +$appliedLists / -$deletedLists")
        return if (appliedTasks + deletedTasks > 0) {
            "applied ${appliedTasks + deletedTasks} task changes"
        } else {
            "up to date"
        }
    }

    private fun computeDiffEntries(
        git: Git,
        preMergeHead: String?,
        postHead: ObjectId?,
    ): List<DiffEntry> {
        if (postHead == null) return emptyList()
        val repo = git.repository
        val newTreeId = repo.resolve("${postHead.name}^{tree}") ?: return emptyList()
        val oldTreeId = if (preMergeHead != null) {
            repo.resolve("$preMergeHead^{tree}") ?: Constants.EMPTY_TREE_ID
        } else {
            Constants.EMPTY_TREE_ID
        }
        return repo.newObjectReader().use { reader ->
            val oldParser = CanonicalTreeParser().apply { reset(reader, oldTreeId) }
            val newParser = CanonicalTreeParser().apply { reset(reader, newTreeId) }
            git.diff()
                .setOldTree(oldParser)
                .setNewTree(newParser)
                .call()
        }
    }

    private fun pathToFileKey(path: String, dirName: String): String =
        path.removePrefix("$dirName/").removeSuffix(".json")

    private fun collectJsonFiles(repoDir: File, dirName: String): List<String> {
        val dir = File(repoDir, dirName)
        if (!dir.exists()) return emptyList()
        return dir.listFiles { f -> f.isFile && f.extension == "json" }
            .orEmpty()
            .map { "$dirName/${it.name}" }
            .sorted()
    }

    private val parentLinkJson = Json { ignoreUnknownKeys = true }

    private fun extractParentLink(taskPath: String, content: String): Pair<String, String>? = try {
        val obj = parentLinkJson.parseToJsonElement(content).jsonObject
        val parentUuid = obj["parentUuid"]?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() && it != "0" }
        val childUuid = pathToFileKey(taskPath, GitJsonExporter.TASKS_DIR)
            .takeIf { it.isNotBlank() && it != "0" }
        if (parentUuid != null && childUuid != null && parentUuid != childUuid) childUuid to parentUuid else null
    } catch (e: Exception) {
        null
    }

    /**
     * Remove legacy name-hash tag files (64-char sha256 hex filenames produced by an intermediate build).
     * Current tag files are named `<tagUuid>.json`; legacy files carry no `remoteId` and must not linger in git.
     * Runs only inside sync while holding [GitRepoLock]; the background mirror never touches un-ledgered files.
     */
    private fun cleanupLegacyTagFiles() {
        val tagsDir = File(repoDir, GitJsonExporter.TAGS_DIR)
        val files = tagsDir.listFiles { f ->
            val key = f.name.removeSuffix(".json")
            f.isFile && f.extension == "json" && key.length == 64 &&
                key.all { c -> c in '0'..'9' || c in 'a'..'f' }
        }.orEmpty()
        for (file in files) {
            if (file.delete()) {
                tag().i("Removed legacy sha256 tag file ${file.name}")
            }
        }
    }

    private fun maskUrl(url: String): String =
        url.replace(Regex("://[^/@]*@"), "://***@")

    // --- Step-by-step progress reporting ---

    private val progressLock = Any()
    private var legacyOnStep: (GitSyncStep) -> Unit = {}
    private val stepStates = mutableListOf<GitSyncStepState>()
    private var currentStepIndex = -1

    private fun beginProgress(plan: List<GitSyncStep>) {
        synchronized(progressLock) {
            stepStates.clear()
            stepStates.addAll(plan.map { GitSyncStepState(it, StepStatus.PENDING) })
            currentStepIndex = -1
            reportProgressLocked(finished = false)
        }
    }

    private fun stepBegin(step: GitSyncStep) {
        legacyOnStep(step)
        synchronized(progressLock) {
            val index = stepStates.indexOfFirst { it.step == step }
            if (index >= 0) {
                currentStepIndex = index
                stepStates[index] = stepStates[index].copy(status = StepStatus.RUNNING)
                reportProgressLocked(finished = false)
            }
        }
    }

    private fun stepSuccess(detail: String? = null) = updateCurrent(StepStatus.SUCCESS, detail)

    private fun stepSkip(detail: String? = null) = updateCurrent(StepStatus.SKIPPED, detail)

    private fun stepFail(detail: String?) {
        synchronized(progressLock) {
            updateCurrentLocked(StepStatus.FAILED, detail)
            reportProgressLocked(finished = true)
        }
    }

    private fun finishProgress() {
        synchronized(progressLock) {
            reportProgressLocked(finished = true)
        }
    }

    private fun updateCurrent(status: StepStatus, detail: String?) {
        synchronized(progressLock) {
            updateCurrentLocked(status, detail)
        }
    }

    private fun updateCurrentLocked(status: StepStatus, detail: String?) {
        if (currentStepIndex !in stepStates.indices) {
            // Pre-flight failure before any step began: attribute to first step (or create one)
            currentStepIndex = 0
            if (stepStates.isEmpty()) {
                stepStates.add(GitSyncStepState(GitSyncStep.PULLING, status, detail))
            }
        }
        if (currentStepIndex in stepStates.indices) {
            stepStates[currentStepIndex] =
                stepStates[currentStepIndex].copy(status = status, detail = detail)
            reportProgressLocked(finished = false)
        }
    }

    private fun reportProgressLocked(finished: Boolean) {
        gitSyncEvents.reportProgress(GitSyncProgress(stepStates.toList(), finished))
    }

    private sealed class MergeOutcome {
        object NoRemoteBranch : MergeOutcome()
        object Clean : MergeOutcome()
        data class Failed(val message: String) : MergeOutcome()
        data class Conflicting(
            val preMergeHead: String?,
            val conflicts: List<GitConflict>,
        ) : MergeOutcome()
    }

    /**
     * Fetch the remote branch and merge it with the default 3-way strategy.
     * Only statuses where MergeStatus.isSuccessful is true (or NoRemoteBranch) count as Clean.
     * Failures (including CHECKOUT_CONFLICT) abort the merge and clean the index so we never
     * push commits on top of an unmerged remote HEAD.
     */
    private fun mergeRemote(git: Git): MergeOutcome {
        val branchName = getBranchName()
        return try {
            val remoteName = "refs/remotes/origin/$branchName"
            tag().i("Fetching origin…")
            git.fetch()
                .setRemote("origin")
                .setTransportConfigCallback(GitTransportCallback(sshKeyManager.keyPath))
                .call()
            val remoteRef = git.repository.findRef(remoteName)
            if (remoteRef == null) {
                tag().i("Remote branch %s does not exist yet, skipping merge", branchName)
                return MergeOutcome.NoRemoteBranch
            }
            val preMergeHead = git.repository.resolve("HEAD")?.name
            tag().i("Merging $remoteName (${remoteRef.objectId.abbreviate(7).name()}) with RESOLVE strategy")
            val result = git.merge()
                .include(remoteRef.objectId)
                .setStrategy(MergeStrategy.RESOLVE)
                .call()
            when {
                result.mergeStatus == MergeResult.MergeStatus.CONFLICTING -> {
                    val conflicts = readConflicts(git)
                    tag().w("Merge conflicting (${conflicts.size} paths): ${conflicts.map { it.path }}")
                    MergeOutcome.Conflicting(preMergeHead, conflicts)
                }
                result.mergeStatus.isSuccessful -> {
                    tag().i("Merge status: ${result.mergeStatus}")
                    MergeOutcome.Clean
                }
                else -> {
                    val paths = if (result.checkoutConflicts.isNullOrEmpty()) {
                        result.failingPaths?.keys ?: emptySet()
                    } else {
                        result.checkoutConflicts
                    }
                    val msg = "Merge status ${result.mergeStatus} (paths: $paths)"
                    tag().e(msg)
                    cleanupMergeState(git)
                    MergeOutcome.Failed(msg)
                }
            }
        } catch (e: Exception) {
            tag().e(e, "Merge failed with exception")
            cleanupMergeState(git)
            MergeOutcome.Failed(e.localizedMessage ?: e.toString())
        }
    }

    private fun cleanupMergeState(git: Git) {
        try {
            if (git.repository.resolve("HEAD") != null) {
                git.reset().setMode(ResetCommand.ResetType.HARD).setRef("HEAD").call()
            }
        } catch (resetError: Exception) {
            tag().w(resetError, "Failed to clean merge state after failed merge")
        }
    }

    /**
     * Read both sides of every conflicted path from the git index
     * (stage 2 = ours, stage 3 = theirs; a missing stage means that side deleted the file).
     */
    private fun readConflicts(git: Git): List<GitConflict> {
        data class Sides(var ours: String? = null, var theirs: String? = null)

        val cache = git.repository.readDirCache()
        val sides = linkedMapOf<String, Sides>()
        git.repository.newObjectReader().use { reader ->
            for (i in 0 until cache.entryCount) {
                val entry = cache.getEntry(i)
                if (entry.stage == DirCacheEntry.STAGE_0) continue
                val content = try {
                    String(reader.open(entry.objectId).bytes, Charsets.UTF_8)
                } catch (e: Exception) {
                    null
                }
                val s = sides.getOrPut(entry.pathString) { Sides() }
                when (entry.stage) {
                    DirCacheEntry.STAGE_2 -> s.ours = content
                    DirCacheEntry.STAGE_3 -> s.theirs = content
                }
            }
        }
        return sides.map { (path, s) ->
            GitConflict(
                path = path,
                type = if (s.ours == null || s.theirs == null) {
                    GitConflict.Type.DELETE_MODIFY
                } else {
                    GitConflict.Type.CONTENT
                },
                ours = s.ours,
                theirs = s.theirs,
            )
        }
    }

    /**
     * Apply per-file resolutions, commit the merge, import "keep remote" task
     * choices into the local DB (so the following export doesn't overwrite them),
     * then finish the normal sync (export → commit → push).
     * Requires every pending conflict to have a resolution.
     */
    suspend fun resolveConflicts(
        resolutions: Map<String, GitResolution>,
        onStep: (GitSyncStep) -> Unit = {},
    ): GitSyncResult {
        gitWorkingTreeMirror.setPaused(true)
        try {
            return gitRepoLock.withLock {
                resolveConflictsLocked(resolutions, onStep)
            }
        } finally {
            gitWorkingTreeMirror.setPaused(false)
        }
    }

    private suspend fun resolveConflictsLocked(
        resolutions: Map<String, GitResolution>,
        onStep: (GitSyncStep) -> Unit,
    ): GitSyncResult = withContext(Dispatchers.IO) {
        val conflicts = conflictStore.conflicts
        if (conflicts.isEmpty()) {
            return@withContext GitSyncResult.Error("No conflicts to resolve")
        }
        val unresolved = conflicts.count { it.path !in resolutions }
        if (unresolved > 0) {
            return@withContext GitSyncResult.Error("$unresolved conflicts still unresolved")
        }
        val authorName = getAuthorName()
        val authorEmail = getAuthorEmail()
        if (authorName.isBlank() || authorEmail.isBlank()) {
            return@withContext GitSyncResult.Error("Git author name and email must be configured")
        }
        try {
            onStep(GitSyncStep.COMMITTING)
            Git.open(repoDir).use { git ->
                conflicts.forEach { conflict ->
                    val chosen = when (resolutions[conflict.path]) {
                        GitResolution.OURS -> conflict.ours
                        else -> conflict.theirs
                    }
                    val file = File(repoDir, conflict.path)
                    if (chosen == null) {
                        file.delete()
                    } else {
                        file.parentFile?.mkdirs()
                        file.writeText(chosen)
                    }
                }
                stageAll(git)
                git.commit()
                    .setCommitter(authorName, authorEmail)
                    .setAuthor(authorName, authorEmail)
                    .setMessage("merge: resolve ${conflicts.size} conflicts")
                    .call()
            }
            tag().i("Merge committed with ${conflicts.size} resolutions")

            // Apply "keep remote" choices into local DB (lists, tags, then tasks), otherwise the
            // upcoming flushUnderLock would overwrite the merged files with local DB state.
            val theirsConflicts = conflicts.filter { resolutions[it.path] == GitResolution.THEIRS }
            // Pass 1: lists and tag definitions before tasks
            for (conflict in theirsConflicts) {
                try {
                    when {
                        conflict.path.startsWith(GitJsonExporter.LISTS_DIR + "/") -> {
                            val listUuid = conflict.path.removePrefix("${GitJsonExporter.LISTS_DIR}/").removeSuffix(".json")
                            if (conflict.theirs != null) {
                                gitTaskImporter.importListFile(conflict.theirs)
                            } else {
                                gitTaskImporter.deleteListByUuid(listUuid)
                            }
                        }
                        conflict.path.startsWith(GitJsonExporter.TAGS_DIR + "/") -> {
                            val tagUuid = pathToFileKey(conflict.path, GitJsonExporter.TAGS_DIR)
                            if (conflict.theirs != null) {
                                gitTaskImporter.importTagFile(conflict.theirs)
                            } else {
                                gitTaskImporter.deleteTagByUuid(tagUuid)
                            }
                        }
                    }
                } catch (e: Exception) {
                    tag().e(e, "Failed to apply resolved metadata for ${conflict.path}")
                }
            }
            // Pass 2: tasks (tags already in DB with exact UUIDs)
            val parentLinks = ArrayList<Pair<String, String>>()
            for (conflict in theirsConflicts) {
                if (!conflict.isTaskConflict) continue
                try {
                    if (conflict.theirs != null) {
                        val taskUuid = GitTaskImporter.uuidFromPath(conflict.path)
                        gitTaskImporter.importTaskFile(conflict.theirs, expectedUuid = taskUuid)
                        extractParentLink(conflict.path, conflict.theirs)?.let { parentLinks += it }
                    } else {
                        gitTaskImporter.deleteTaskByUuid(GitTaskImporter.uuidFromPath(conflict.path))
                    }
                } catch (e: Exception) {
                    tag().e(e, "Failed to apply resolved remote version for ${conflict.path}")
                }
            }
            gitTaskImporter.applyParentLinks(parentLinks)
            conflictStore.clear()
            gitWorkingTreeMirror.flushUnderLock()
            val result = syncToGitLocked(onStep)
            refreshBroadcaster.broadcastRefresh()
            result
        } catch (e: Exception) {
            tag().e(e, "Failed to resolve conflicts")
            GitSyncResult.Error("Resolve failed: ${e.localizedMessage}", e)
        }
    }

    /**
     * Abort the pending merge: hard-reset back to the pre-merge HEAD (local commits made before the
     * merge are preserved; merge changes are discarded) and clear the conflict store.
     */
    suspend fun abortMerge(): Boolean {
        gitWorkingTreeMirror.setPaused(true)
        try {
            return gitRepoLock.withLock {
                val head = conflictStore.preMergeHead ?: return@withLock false
                withContext(Dispatchers.IO) {
                    try {
                        Git.open(repoDir).use { git ->
                            git.reset()
                                .setMode(ResetCommand.ResetType.HARD)
                                .setRef(head)
                                .call()
                        }
                        conflictStore.clear()
                        gitWorkingTreeMirror.flushUnderLock()
                        refreshBroadcaster.broadcastRefresh()
                        tag().i("Merge aborted, reset to $head")
                        true
                    } catch (e: Exception) {
                        tag().e(e, "Failed to abort merge")
                        false
                    }
                }
            }
        } finally {
            gitWorkingTreeMirror.setPaused(false)
        }
    }

    val hasPendingConflicts: Boolean
        get() = conflictStore.hasConflicts

    /**
     * Checkout the target branch, creating it from origin (or from remote default HEAD)
     * if it doesn't exist locally. Throws on failure so sync never commits to the wrong branch.
     */
    private fun checkoutBranch(git: Git) {
        val branchName = getBranchName()
        val targetRef = "refs/heads/$branchName"
        val existing: Ref? = git.repository.exactRef(targetRef)
        if (existing != null) {
            if (git.repository.fullBranch != targetRef) {
                git.checkout().setName(branchName).call()
            }
        } else {
            val remoteBranch = "origin/$branchName"
            val remoteSha = git.repository.resolve(remoteBranch)
            when {
                remoteSha != null -> {
                    git.checkout()
                        .setCreateBranch(true)
                        .setName(branchName)
                        .setStartPoint(remoteBranch)
                        .setUpstreamMode(CreateBranchCommand.SetupUpstreamMode.TRACK)
                        .call()
                }
                git.repository.resolve("HEAD") == null && git.repository.fullBranch == targetRef -> {
                    // Already on the target unborn branch of an empty clone (e.g. empty repo)
                    tag().i("Already on unborn branch $branchName")
                    return
                }
                else -> {
                    git.checkout()
                        .setCreateBranch(true)
                        .setName(branchName)
                        .setUpstreamMode(CreateBranchCommand.SetupUpstreamMode.NOTRACK)
                        .call()
                }
            }
        }
        tag().i("Branch checkout complete: $branchName (fullBranch=${git.repository.fullBranch})")
    }

    /**
     * Delete the local git repo to force a fresh clone on next sync.
     */
    suspend fun resetLocalRepo() = withContext(Dispatchers.IO) {
        gitWorkingTreeMirror.setPaused(true)
        try {
            gitRepoLock.withLock {
                repoDir.deleteRecursively()
                conflictStore.clear()
                gitWorkingTreeMirror.clearCaches()
            }
        } finally {
            gitWorkingTreeMirror.setPaused(false)
        }
        tag().i("Local git repo deleted")
    }

    // --- Preference accessors ---

    fun getRepoUrl(): String =
        preferences.getStringValue(R.string.p_git_sync_repo_url) ?: ""

    fun setRepoUrl(url: String) =
        preferences.setString(R.string.p_git_sync_repo_url, url)

    fun getBranchName(): String =
        preferences.getStringValue(R.string.p_git_sync_branch) ?: DEFAULT_BRANCH

    fun setBranchName(branch: String) =
        preferences.setString(R.string.p_git_sync_branch, branch)

    fun getAuthorName(): String =
        preferences.getStringValue(R.string.p_git_sync_author_name) ?: ""

    fun setAuthorName(name: String) =
        preferences.setString(R.string.p_git_sync_author_name, name)

    fun getAuthorEmail(): String =
        preferences.getStringValue(R.string.p_git_sync_author_email) ?: ""

    fun setAuthorEmail(email: String) =
        preferences.setString(R.string.p_git_sync_author_email, email)

    val isEnabled: Boolean
        get() = preferences.getBoolean(R.string.p_git_sync_enabled, false)

    fun setEnabled(enabled: Boolean) =
        preferences.setBoolean(R.string.p_git_sync_enabled, enabled)

    val lastSyncTime: Long
        get() = preferences.getLong(R.string.p_git_sync_last, 0L)

    private fun buildCommitMessage(taskCount: Int): String {
        val timestamp = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
            .format(java.util.Date())
        return "sync: $taskCount tasks at $timestamp"
    }

    companion object {
        private const val GIT_SYNC_DIR = "git-sync"
        private const val DEFAULT_BRANCH = "main"
    }
}
