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
import com.pisces312.todogit.R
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
    private val gitJsonExporter: GitJsonExporter,
    private val sshKeyManager: SshKeyManager,
    private val preferences: Preferences,
    private val conflictStore: GitConflictStore,
    private val gitTaskImporter: GitTaskImporter,
    private val gitSyncEvents: GitSyncEvents,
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
    suspend fun initOrCloneRepo(onStep: (GitSyncStep) -> Unit = {}): GitSyncResult = withContext(Dispatchers.IO) {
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
                val git = Git.open(repoDir)
                val storedUrl = git.repository.config.getString("remote", "origin", "url")
                if (storedUrl != repoUrl) {
                    // URL changed, update it
                    git.remoteSetUrl()
                        .setRemoteName("origin")
                        .setRemoteUri(org.eclipse.jgit.transport.URIish(repoUrl))
                        .call()
                    tag().i("Updated remote URL from $storedUrl to $repoUrl")
                }
                git.close()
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
     * Perform the full sync: (clone) → checkout → merge pull → export → add → commit → push.
     * Step-by-step progress is reported to [GitSyncEvents] for the UI, and every step
     * verifies its real outcome (in particular push ref statuses, which JGit does not throw on).
     */
    suspend fun syncToGit(onStep: (GitSyncStep) -> Unit = {}): GitSyncResult = withContext(Dispatchers.IO) {
        legacyOnStep = onStep
        val repoUrl = getRepoUrl()
        tag().i("=== Git sync started (repo=${maskUrl(repoUrl)}, branch=${getBranchName()}) ===")
        beginProgress(buildList {
            if (!isRepoInitialized) add(GitSyncStep.CLONING)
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
        if (conflictStore.hasConflicts) {
            val count = conflictStore.conflicts.size
            val msg = context.getString(R.string.git_sync_conflicts, count)
            tag().w("Sync paused: $count unresolved conflicts pending; resolve or abort them first")
            stepFail(msg)
            return@withContext GitSyncResult.Conflicts(count)
        }

        if (!isRepoInitialized) {
            tag().i("Repo not initialized, cloning")
            stepBegin(GitSyncStep.CLONING)
            val initResult = initOrCloneRepo {}
            if (initResult is GitSyncResult.Error) {
                stepFail(initResult.message)
                return@withContext initResult
            }
            stepSuccess("cloned")
        }

        try {
            val (hasChanges, exportedCount) = Git.open(repoDir).use { git ->
                val branchName = getBranchName()

                // 1. Checkout + merge pull
                stepBegin(GitSyncStep.PULLING)
                tag().i("Checking out branch $branchName")
                checkoutBranch(git)
                val prePullHead = git.repository.resolve("HEAD")?.abbreviate(7)?.name() ?: "unborn"
                tag().i("Local HEAD before merge: $prePullHead")

                // Discard leftover uncommitted export files from earlier failed runs so merge/checkout
                // does not fail with CheckoutConflictException on stale files.
                if (git.repository.resolve("HEAD") != null) {
                    val preStatus = git.status().call()
                    if (!preStatus.isClean) {
                        tag().w("Working tree has leftover uncommitted changes, resetting to HEAD before merge")
                        git.reset().setMode(ResetCommand.ResetType.HARD).setRef("HEAD").call()
                    }
                }

                tag().i("Merging remote branch $branchName")
                when (val outcome = mergeRemote(git)) {
                    is MergeOutcome.Conflicting -> {
                        conflictStore.save(outcome.preMergeHead, outcome.conflicts)
                        tag().w("Merge produced ${outcome.conflicts.size} conflicts, sync paused")
                        stepFail(context.getString(R.string.git_sync_conflicts, outcome.conflicts.size))
                        return@withContext GitSyncResult.Conflicts(outcome.conflicts.size)
                    }
                    is MergeOutcome.Failed -> {
                        tag().e("Pull/merge failed: ${outcome.message}. Push skipped to avoid diverging.")
                        stepFail(outcome.message)
                        return@withContext GitSyncResult.Error("Pull failed: ${outcome.message}")
                    }
                    else -> {
                        val postHead = git.repository.resolve("HEAD")?.abbreviate(7)?.name() ?: "unborn"
                        tag().i("Pull complete ($outcome), HEAD=$postHead")
                        stepSuccess()
                    }
                }

                // 2. Export JSON files
                stepBegin(GitSyncStep.EXPORTING)
                val taskCount = gitJsonExporter.exportTo(repoDir)
                val taskFiles = File(repoDir, GitJsonExporter.TASKS_DIR)
                    .listFiles()?.count { it.extension == "json" } ?: 0
                tag().i("Exported $taskCount tasks ($taskFiles task files in working tree)")
                stepSuccess("$taskCount tasks")

                // 3. Stage & commit
                git.add().addFilepattern(".").setRenormalize(false).call()
                git.add().setUpdate(true).addFilepattern(".").setRenormalize(false).call()
                val status = git.status().call()
                val hasChanges = status.hasUncommittedChanges()
                tag().i(
                    "git add done: added=${status.added.size} changed=${status.changed.size} " +
                        "removed=${status.removed.size} modified=${status.modified.size} " +
                        "missing=${status.missing.size} untracked=${status.untracked.size}, hasChanges=$hasChanges"
                )

                if (hasChanges) {
                    stepBegin(GitSyncStep.COMMITTING)
                    val authorName = getAuthorName()
                    val authorEmail = getAuthorEmail()
                    if (authorName.isBlank() || authorEmail.isBlank()) {
                        val message = "Git author name and email must be configured"
                        stepFail(message)
                        return@withContext GitSyncResult.Error(message)
                    }
                    val commitMessage = buildCommitMessage(taskCount)
                    val commit = git.commit()
                        .setCommitter(authorName, authorEmail)
                        .setAuthor(authorName, authorEmail)
                        .setMessage(commitMessage)
                        .call()
                    val shortSha = commit.name.take(7)
                    tag().i("Committed $shortSha: $commitMessage")
                    stepSuccess(shortSha)
                } else {
                    stepBegin(GitSyncStep.COMMITTING)
                    tag().i("No changes to commit (index matches HEAD)")
                    stepSkip("no changes")
                }

                // 4. Push (verify both ancestry and per-ref push status; JGit does not throw on rejection)
                stepBegin(GitSyncStep.PUSHING)
                val localHead = git.repository.resolve("HEAD")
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
                    // Fallback verification if the server sent no per-ref report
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
                hasChanges to taskCount
            }

            preferences.setLong(R.string.p_git_sync_last, System.currentTimeMillis())
            finishProgress()
            val result = if (hasChanges) GitSyncResult.Success(exportedCount) else GitSyncResult.NoChanges(exportedCount)
            tag().i("Sync complete: ${if (hasChanges) "$exportedCount tasks pushed" else "no changes, remote up to date"}")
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
            val git = Git.open(repoDir)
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
            git.add().addFilepattern(".").setRenormalize(false).call()
            git.add().setUpdate(true).addFilepattern(".").setRenormalize(false).call()
            git.commit()
                .setCommitter(authorName, authorEmail)
                .setAuthor(authorName, authorEmail)
                .setMessage("merge: resolve ${conflicts.size} conflicts")
                .call()
            git.close()
            tag().i("Merge committed with ${conflicts.size} resolutions")

            // Import "keep remote" task choices into the local DB, otherwise the
            // upcoming export would overwrite the remote version with local DB state.
            conflicts
                .filter { resolutions[it.path] == GitResolution.THEIRS && it.isTaskConflict }
                .forEach { conflict ->
                    try {
                        if (conflict.theirs != null) {
                            gitTaskImporter.importTaskFile(conflict.theirs)
                        } else {
                            gitTaskImporter.deleteTaskByUuid(
                                GitTaskImporter.uuidFromPath(conflict.path)
                            )
                        }
                    } catch (e: Exception) {
                        tag().e(e, "Failed to import remote version for ${conflict.path}")
                    }
                }
            conflictStore.clear()
            syncToGit(onStep)
        } catch (e: Exception) {
            tag().e(e, "Failed to resolve conflicts")
            GitSyncResult.Error("Resolve failed: ${e.localizedMessage}", e)
        }
    }

    /**
     * Abort the pending merge: hard-reset to the pre-merge HEAD and clear the
     * conflict store. Local un-pushed commits are lost; remote wins entirely.
     */
    suspend fun abortMerge(): Boolean = withContext(Dispatchers.IO) {
        val head = conflictStore.preMergeHead ?: return@withContext false
        try {
            val git = Git.open(repoDir)
            git.reset()
                .setMode(ResetCommand.ResetType.HARD)
                .setRef(head)
                .call()
            git.close()
            conflictStore.clear()
            tag().i("Merge aborted, reset to $head")
            true
        } catch (e: Exception) {
            tag().e(e, "Failed to abort merge")
            false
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
    fun resetLocalRepo() {
        repoDir.deleteRecursively()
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
