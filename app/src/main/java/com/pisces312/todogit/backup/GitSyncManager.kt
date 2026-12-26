package com.pisces312.todogit.backup

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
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
import org.eclipse.jgit.lib.Constants
import com.pisces312.todogit.R
import com.pisces312.todogit.broadcast.RefreshBroadcaster
import com.pisces312.todogit.data.entity.GitSyncCheckpoint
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
    private val gitMergeImporter: GitMergeImporter,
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

    private fun cloneRepo(repoUrl: String, branchName: String): GitSyncResult {
        // Clone the repository; if the configured branch does not exist on the remote yet,
        // fall back to cloning the remote's default branch and let checkoutBranch create the target.
        return try {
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

    private fun updateRemoteUrl(git: Git, repoUrl: String) {
        val storedUrl = git.repository.config.getString("remote", "origin", "url")
        if (storedUrl != repoUrl) {
            git.remoteSetUrl()
                .setRemoteName("origin")
                .setRemoteUri(org.eclipse.jgit.transport.URIish(repoUrl))
                .call()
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

    private suspend fun <T> runWithPausedMirror(block: suspend () -> T): T = gitRepoLock.withLock {
        gitWorkingTreeMirror.setPaused(true)
        try {
            block()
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
        val authorName = getAuthorName()
        val authorEmail = getAuthorEmail()
        if (authorName.isBlank() || authorEmail.isBlank()) {
            val message = "Git author name and email must be configured"
            tag().e("Sync aborted: $message")
            stepFail(message)
            return@withContext GitSyncResult.Error(message)
        }

        try {
            if (!hadRepo) {
                stepBegin(GitSyncStep.CLONING)
                check(gitMergeImporter.checkpoints.pending() == null) { "Git workspace is missing with an import pending" }
                gitMergeImporter.checkpoints.clear()
                conflictStore.clear()
                gitWorkingTreeMirror.clearCaches()
                val initResult = cloneRepo(repoUrl, branchName)
                if (initResult is GitSyncResult.Error) {
                    stepFail(initResult.message)
                    return@withContext initResult
                }
                stepSuccess("cloned")
            }
            val (pushedNewCommits, taskCount) = Git.open(repoDir).use { git ->
                val targetRef = "refs/heads/$branchName"

                // 1. Pull (commit local working-tree modifications first, then native fetch + merge)
                stepBegin(GitSyncStep.PULLING)
                resumePendingImport(git, rebuildWorkspace)?.let { return@withContext it }
                updateRemoteUrl(git, repoUrl)

                if (rebuildWorkspace) {
                    if (git.repository.resolve(Constants.HEAD) != null) {
                        git.reset().setMode(ResetCommand.ResetType.HARD).setRef(Constants.HEAD).call()
                    }
                    if (git.repository.fullBranch != targetRef) {
                        checkoutBranch(git)
                    }
                    // Wipe old non-hidden exported data and re-export everything from Room DB
                    gitWorkingTreeMirror.rebuildWorkspaceUnderLock(repoDir)
                    commitWorkingTreeIfNeeded(git, authorName, authorEmail, null)
                } else {
                    val currentRef = git.repository.fullBranch
                    if (currentRef != targetRef) {
                        if (gitMergeImporter.checkpoints.get(currentRef)?.appliedCommit != null) {
                            gitWorkingTreeMirror.flushUnderLock()
                            commitWorkingTreeIfNeeded(git, authorName, authorEmail, "sync: local changes before branch switch")
                        }
                        checkoutBranch(git)
                        gitWorkingTreeMirror.clearCaches()
                    }
                    if (gitMergeImporter.checkpoints.get(targetRef)?.appliedCommit == null) {
                        reconcileInitial(git)?.let { return@withContext it }
                    }
                    gitWorkingTreeMirror.flushUnderLock()
                    commitWorkingTreeIfNeeded(git, authorName, authorEmail, null)
                }

                val preMergeHead = git.repository.resolve(Constants.HEAD)?.name
                val checkpoint = gitMergeImporter.prepare(
                    git.repository,
                    preMergeHead,
                    reconcile = !rebuildWorkspace && gitMergeImporter.checkpoints.get(targetRef)?.appliedCommit == null,
                )

                when (val outcome = mergeRemote(git)) {
                    is MergeOutcome.Conflicting -> {
                        conflictStore.save(preMergeHead, outcome.conflicts)
                        return@withContext reportConflicts()
                    }
                    is MergeOutcome.Failed -> {
                        if (git.repository.resolve(Constants.HEAD)?.name == preMergeHead && !hasMergeHead(git)) {
                            gitMergeImporter.checkpoints.discardPending()
                        }
                        tag().e("Pull/merge failed: ${outcome.message}. Push skipped to avoid diverging.")
                        stepFail(outcome.message)
                        return@withContext GitSyncResult.Error("Pull failed: ${outcome.message}")
                    }
                    else -> {
                        applyPendingImport(git, checkpoint)?.let { return@withContext it }
                        stepSuccess()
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
        } catch (e: CancellationException) {
            throw e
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

    private fun hasMergeHead(git: Git): Boolean =
        File(git.repository.directory, Constants.MERGE_HEAD).exists()

    /**
     * Recover before any Room-to-file write. A pending checkpoint without MERGE_HEAD
     * may already have a committed merge, even if the conflict screen was never cleared.
     */
    private suspend fun resumePendingImport(git: Git, rebuildWorkspace: Boolean): GitSyncResult.Conflicts? {
        val repo = git.repository
        val head = repo.resolve(Constants.HEAD)?.name
        conflictStore.initialBranch?.let { branch ->
            if (!rebuildWorkspace && branch == repo.fullBranch && head == conflictStore.preMergeHead &&
                gitMergeImporter.checkpoints.get(branch)?.appliedCommit != head
            ) {
                return reportConflicts()
            }
            conflictStore.clear()
        }
        var checkpoint = gitMergeImporter.checkpoints.pending()
        check(checkpoint == null || checkpoint.branch == repo.fullBranch) {
            "Pending Git import belongs to ${checkpoint?.branch}"
        }
        val mergeCommitted = checkpoint != null && checkpoint.baseCommit != head

        if (hasMergeHead(git) && !mergeCommitted) {
            if (!rebuildWorkspace && !conflictStore.hasConflicts) {
                val conflicts = readConflicts(git)
                if (conflicts.isNotEmpty()) conflictStore.save(head, conflicts)
            }
            if (!rebuildWorkspace && conflictStore.hasConflicts) return reportConflicts()

            git.reset().setMode(ResetCommand.ResetType.HARD).setRef(Constants.HEAD).call()
            gitMergeImporter.checkpoints.discardPending()
            conflictStore.clear()
            gitWorkingTreeMirror.clearCaches()
            return null
        }

        // A merge resolved before checkpoints were introduced may still have its saved base.
        if (checkpoint == null && conflictStore.hasConflicts && conflictStore.importHead == null &&
            head != conflictStore.preMergeHead &&
            gitMergeImporter.checkpoints.get(repo.fullBranch)?.appliedCommit != head
        ) {
            checkpoint = gitMergeImporter.prepare(repo, conflictStore.preMergeHead, reconcile = true)
        }
        if (checkpoint != null) {
            if (hasMergeHead(git)) {
                check(!repo.readDirCache().hasUnmergedPaths()) { "Committed merge still has unmerged paths" }
                repo.writeMergeHeads(null)
                repo.writeMergeCommitMsg(null)
            }
            tag().i("Resuming pending Git import at $head")
            applyPendingImport(git, checkpoint)?.let { return it }
        }
        if (conflictStore.hasConflicts) conflictStore.clear()
        return null
    }

    private suspend fun applyPendingImport(
        git: Git,
        checkpoint: GitSyncCheckpoint,
        expectedConflicts: List<GitConflict> = emptyList(),
        resolutions: Map<String, GitResolution> = emptyMap(),
    ): GitSyncResult.Conflicts? = when (val result = gitMergeImporter.apply(git.repository, checkpoint, expectedConflicts, resolutions)) {
        is GitMergeImportResult.Conflicts -> {
            val head = checkNotNull(git.repository.resolve(Constants.HEAD)).name
            conflictStore.save(checkpoint.baseCommit, result.conflicts, importHead = head)
            reportConflicts()
        }
        is GitMergeImportResult.Applied -> {
            // The merged file can name a missing list even when the imported task matches Room's old stamp.
            gitWorkingTreeMirror.invalidateTasks(result.importedTaskUuids + result.keptLocalTaskUuids)
            conflictStore.clear()
            refreshBroadcaster.broadcastRefresh()
            tag().i("Applied ${result.taskChanges} task changes, kept ${result.keptLocalTaskUuids.size} local versions")
            null
        }
    }

    private suspend fun reconcileInitial(
        git: Git,
        expected: List<GitConflict> = emptyList(),
        resolutions: Map<String, GitResolution> = emptyMap(),
    ): GitSyncResult.Conflicts? {
        val repo = git.repository
        val head = repo.resolve(Constants.HEAD) ?: return null
        val conflicts = gitMergeImporter.reconcileInitial(repo, expected, resolutions)
        if (conflicts.isNotEmpty()) {
            conflictStore.save(head.name, conflicts, initialBranch = repo.fullBranch)
            return reportConflicts()
        }
        if (conflictStore.initialBranch != null) conflictStore.clear()
        refreshBroadcaster.broadcastRefresh()
        return null
    }

    private fun reportConflicts(): GitSyncResult.Conflicts {
        val count = conflictStore.conflicts.size
        stepFail(context.getString(R.string.git_sync_conflicts, count))
        return GitSyncResult.Conflicts(count)
    }

    /**
     * Remove legacy name-hash tag files (64-char sha256 hex filenames produced by an intermediate build).
     * Current tag files are named `<tagUuid>.json`; legacy files carry no `remoteId` and must not linger in git.
     * Runs only inside sync while holding [GitRepoLock]; the background mirror never touches un-ledgered files.
     */
    private fun cleanupLegacyTagFiles() {
        val tagsDir = File(repoDir, GitJsonExporter.TAGS_DIR)
        val files = tagsDir.listFiles { it.isFile && GitMergeImporter.isLegacyTagPath(it.name) }.orEmpty()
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
        data class Conflicting(val conflicts: List<GitConflict>) : MergeOutcome()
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
            tag().i("Merging $remoteName (${remoteRef.objectId.abbreviate(7).name()}) with RESOLVE strategy")
            val result = git.merge()
                .include(remoteRef.objectId)
                .setStrategy(MergeStrategy.RESOLVE)
                .call()
            when {
                result.mergeStatus == MergeResult.MergeStatus.CONFLICTING -> {
                    val conflicts = readConflicts(git)
                    tag().w("Merge conflicting (${conflicts.size} paths): ${conflicts.map { it.path }}")
                    MergeOutcome.Conflicting(conflicts)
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
                val content = String(reader.open(entry.objectId).bytes, Charsets.UTF_8)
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

    suspend fun resolveConflicts(
        resolutions: Map<String, GitResolution>,
        onStep: (GitSyncStep) -> Unit = {},
    ): GitSyncResult = runWithPausedMirror { resolveConflictsLocked(resolutions, onStep) }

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
            Git.open(repoDir).use { git ->
                val initialBranch = conflictStore.initialBranch
                val importHead = conflictStore.importHead
                if (initialBranch != null) {
                    val head = git.repository.resolve(Constants.HEAD)?.name
                    check(git.repository.fullBranch == initialBranch && head == conflictStore.preMergeHead) {
                        "First-sync conflict no longer matches the checked-out commit"
                    }
                    if (gitMergeImporter.checkpoints.get(initialBranch)?.appliedCommit != head) {
                        reconcileInitial(git, conflicts, resolutions)?.let { return@withContext it }
                    }
                } else if (importHead != null) {
                    val checkpoint = gitMergeImporter.checkpoints.pending()
                    if (checkpoint != null) {
                        check(git.repository.resolve(Constants.HEAD)?.name == importHead &&
                            checkpoint.baseCommit == conflictStore.preMergeHead
                        ) { "Pending Git import no longer matches the conflict" }
                        applyPendingImport(git, checkpoint, conflicts, resolutions)?.let { return@withContext it }
                    }
                } else if (hasMergeHead(git)) {
                    val repo = git.repository
                    val base = conflictStore.preMergeHead
                    check(repo.resolve(Constants.HEAD)?.name == base) { "Git conflict base no longer matches HEAD" }
                    val checkpoint = gitMergeImporter.checkpoints.pending()
                    if (checkpoint == null) {
                        gitMergeImporter.prepare(
                            repo,
                            base,
                            reconcile = gitMergeImporter.checkpoints.get(repo.fullBranch)?.appliedCommit == null,
                        )
                    } else {
                        check(checkpoint.branch == repo.fullBranch && checkpoint.baseCommit == base) {
                            "Pending Git import does not match the conflict"
                        }
                    }
                    onStep(GitSyncStep.COMMITTING)
                    for (conflict in conflicts) {
                        val chosen = if (resolutions.getValue(conflict.path) == GitResolution.OURS) {
                            conflict.ours
                        } else {
                            conflict.theirs
                        }
                        val file = File(repoDir, conflict.path)
                        if (chosen == null) {
                            check(!file.exists() || file.delete()) { "Could not delete ${conflict.path}" }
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
            }
            // Normal sync replays the entire merge before flushing the Room mirror.
            syncToGitLocked(onStep)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            tag().e(e, "Failed to resolve conflicts")
            GitSyncResult.Error("Resolve failed: ${e.localizedMessage}", e)
        }
    }

    /**
     * Abort an uncommitted merge and preserve the local commit from before it.
     */
    suspend fun abortMerge(): Boolean = runWithPausedMirror {
        val head = conflictStore.preMergeHead ?: return@runWithPausedMirror false
        withContext(Dispatchers.IO) {
            try {
                if (conflictStore.initialBranch != null) {
                    conflictStore.clear()
                    return@withContext true
                }
                Git.open(repoDir).use { git ->
                    val actualHead = git.repository.resolve(Constants.HEAD)?.name
                    val importHead = conflictStore.importHead
                    if (importHead != null) {
                        val checkpoint = gitMergeImporter.checkpoints.pending()
                        if (actualHead != importHead || checkpoint == null || checkpoint.baseCommit != head ||
                            checkpoint.branch != git.repository.fullBranch
                        ) return@withContext false
                    } else if (!hasMergeHead(git) || actualHead != head) {
                        return@withContext false
                    }
                    git.reset().setMode(ResetCommand.ResetType.HARD).setRef(head).call()
                }
                gitMergeImporter.checkpoints.discardPending()
                conflictStore.clear()
                gitWorkingTreeMirror.flushUnderLock()
                refreshBroadcaster.broadcastRefresh()
                tag().i("Merge aborted, reset to $head")
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                tag().e(e, "Failed to abort merge")
                false
            }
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
    suspend fun resetLocalRepo() = runWithPausedMirror {
        withContext(Dispatchers.IO) {
            if (!repoDir.deleteRecursively()) {
                tag().e("Could not delete local Git workspace")
                return@withContext
            }
            gitMergeImporter.checkpoints.clear()
            conflictStore.clear()
            gitWorkingTreeMirror.clearCaches()
            tag().i("Local git repo deleted")
        }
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

    /** Whether the pull-to-sync hint is shown between the list title and toolbar buttons. */
    var isPullSyncHintEnabled: Boolean
        get() = preferences.getBoolean(R.string.p_git_sync_pull_hint, true)
        set(value) = preferences.setBoolean(R.string.p_git_sync_pull_hint, value)

    /**
     * Reasons why pull-to-sync cannot run right now (empty when Git sync is ready to use).
     * An un-cloned repository is still considered configured because first sync clones it.
     * Each returned integer is a string resource ID describing one missing setting.
     */
    fun missingConfigReasons(): List<Int> = buildList {
        if (!isEnabled) add(R.string.git_sync_missing_enabled)
        if (getRepoUrl().isBlank()) add(R.string.git_sync_missing_repo_url)
        if (!sshKeyManager.hasKey) add(R.string.git_sync_missing_ssh_key)
        if (getAuthorName().isBlank() || getAuthorEmail().isBlank()) {
            add(R.string.git_sync_missing_author)
        }
    }

    fun isSyncConfigured(): Boolean = missingConfigReasons().isEmpty()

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
