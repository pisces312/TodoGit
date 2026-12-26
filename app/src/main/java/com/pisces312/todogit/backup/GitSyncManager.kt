package com.pisces312.todogit.backup

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.api.MergeResult
import org.eclipse.jgit.api.ResetCommand
import org.eclipse.jgit.api.errors.TransportException
import org.eclipse.jgit.dircache.DirCacheEntry
import org.eclipse.jgit.lib.Ref
import org.eclipse.jgit.merge.MergeStrategy
import org.eclipse.jgit.transport.RefSpec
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

        // Clone the repository
        onStep(GitSyncStep.CLONING)
        try {
            val git = Git.cloneRepository()
                .setURI(repoUrl)
                .setDirectory(repoDir)
                .setBranch(getBranchName())
                .setTransportConfigCallback(GitTransportCallback(sshKeyManager.keyPath))
                .call()
            git.close()
            tag().i("Cloned repository from $repoUrl")
            GitSyncResult.Success(0)
        } catch (e: TransportException) {
            tag().e(e, "Transport error during clone")
            // Clean up failed clone
            repoDir.deleteRecursively()
            GitSyncResult.Error("Clone failed: ${e.localizedMessage}", e)
        } catch (e: Exception) {
            tag().e(e, "Failed to clone repository")
            repoDir.deleteRecursively()
            GitSyncResult.Error("Clone failed: ${e.localizedMessage}", e)
        }
    }

    /**
     * Perform the full sync: (clone) → pull → export → add → commit → push.
     * Step-by-step progress is reported to [GitSyncEvents] for the UI.
     */
    suspend fun syncToGit(onStep: (GitSyncStep) -> Unit = {}): GitSyncResult = withContext(Dispatchers.IO) {
        legacyOnStep = onStep
        // Pre-flight checks
        val repoUrl = getRepoUrl()
        if (repoUrl.isBlank()) {
            return@withContext GitSyncResult.Error("Git repository URL not configured")
        }
        if (!sshKeyManager.hasKey) {
            return@withContext GitSyncResult.Error("SSH key not configured")
        }

        beginProgress(buildList {
            if (!isRepoInitialized) add(GitSyncStep.CLONING)
            add(GitSyncStep.PULLING)
            add(GitSyncStep.EXPORTING)
            add(GitSyncStep.COMMITTING)
            add(GitSyncStep.PUSHING)
        })

        // Ensure repo is initialized
        if (!isRepoInitialized) {
            tag().i("Repo not initialized, will clone")
            stepBegin(GitSyncStep.CLONING)
            val initResult = initOrCloneRepo {}
            if (initResult is GitSyncResult.Error) {
                stepFail(initResult.message)
                return@withContext initResult
            }
            stepSuccess()
        }

        try {
            val git = Git.open(repoDir)

            // Checkout the target branch
            val branchName = getBranchName()
            tag().i("Checking out branch $branchName")
            checkoutBranch(git)

            // Pull remote changes first to avoid conflicts
            stepBegin(GitSyncStep.PULLING)
            tag().i("Starting pull from remote ($branchName)")
            when (val outcome = mergeRemote(git)) {
                is MergeOutcome.Conflicting -> {
                    git.close()
                    conflictStore.save(outcome.preMergeHead, outcome.conflicts)
                    tag().w("Merge produced ${outcome.conflicts.size} conflicts, sync paused")
                    stepFail(context.getString(R.string.git_sync_conflicts, outcome.conflicts.size))
                    return@withContext GitSyncResult.Conflicts(outcome.conflicts.size)
                }
                else -> {
                    tag().i("Pull complete ($outcome)")
                    stepSuccess()
                }
            }

            // Export JSON to repo working directory
            stepBegin(GitSyncStep.EXPORTING)
            val taskCount = gitJsonExporter.exportTo(repoDir)
            tag().i("Exported ${taskCount} tasks to ${repoDir.absolutePath}")
            stepSuccess("$taskCount")

            // git add .
            tag().i("Running git add")
            git.add()
                .addFilepattern(".")
                .setRenormalize(false)
                .call()
            // Also stage deletions
            git.add()
                .setUpdate(true)
                .addFilepattern(".")
                .setRenormalize(false)
                .call()
            tag().i("git add complete")

            // Check if there are changes to commit
            val status = git.status().call()
            val hasChanges = status.hasUncommittedChanges()
            tag().i("Status: hasUncommittedChanges=$hasChanges")

            if (hasChanges) {
                // git commit
                stepBegin(GitSyncStep.COMMITTING)
                val authorName = getAuthorName()
                val authorEmail = getAuthorEmail()
                if (authorName.isBlank() || authorEmail.isBlank()) {
                    val message = "Git author name and email must be configured"
                    git.close()
                    stepFail(message)
                    return@withContext GitSyncResult.Error(message)
                }

                val commitMessage = buildCommitMessage(taskCount)
                git.commit()
                    .setCommitter(authorName, authorEmail)
                    .setAuthor(authorName, authorEmail)
                    .setMessage(commitMessage)
                    .call()
                tag().i("Committed: $commitMessage")
                stepSuccess()
            } else {
                tag().i("No changes to commit (working tree clean)")
                stepSkip()
            }

            // git push - ALWAYS attempt push
            stepBegin(GitSyncStep.PUSHING)
            tag().i("Starting push to origin/$branchName")
            val pushRefSpec = RefSpec("refs/heads/$branchName:refs/heads/$branchName")
            try {
                git.push()
                    .setRemote("origin")
                    .setRefSpecs(pushRefSpec)
                    .setTransportConfigCallback(GitTransportCallback(sshKeyManager.keyPath))
                    .call()
                tag().i("Push successful")
                stepSuccess()
            } catch (e: Exception) {
                tag().e(e, "Push failed")
                git.close()
                stepFail(e.localizedMessage)
                throw e
            }

            git.close()

            // Update last sync time
            preferences.setLong(R.string.p_git_sync_last, System.currentTimeMillis())

            finishProgress()
            val result = if (hasChanges) GitSyncResult.Success(taskCount) else GitSyncResult.NoChanges(taskCount)
            tag().i("Sync complete: ${if (hasChanges) "$taskCount tasks pushed" else "no changes, push done"}")
            result
        } catch (e: TransportException) {
            tag().e(e, "Transport error during sync")
            stepFail(e.localizedMessage)
            GitSyncResult.Error("Sync failed: ${e.localizedMessage}. Check your SSH key.", e)
        } catch (e: Exception) {
            tag().e(e, "Sync failed")
            stepFail(e.localizedMessage)
            GitSyncResult.Error("Sync failed: ${e.localizedMessage}", e)
        }
    }

    // --- Step-by-step progress reporting ---

    private var legacyOnStep: (GitSyncStep) -> Unit = {}
    private val stepStates = mutableListOf<GitSyncStepState>()
    private var currentStepIndex = -1

    private fun beginProgress(plan: List<GitSyncStep>) {
        stepStates.clear()
        stepStates.addAll(plan.map { GitSyncStepState(it, StepStatus.PENDING) })
        currentStepIndex = -1
        reportProgress(finished = false)
    }

    private fun stepBegin(step: GitSyncStep) {
        legacyOnStep(step)
        val index = stepStates.indexOfFirst { it.step == step }
        if (index >= 0) {
            currentStepIndex = index
            stepStates[index] = stepStates[index].copy(status = StepStatus.RUNNING)
            reportProgress(finished = false)
        }
    }

    private fun stepSuccess(detail: String? = null) = updateCurrent(StepStatus.SUCCESS, detail)

    private fun stepSkip(detail: String? = null) = updateCurrent(StepStatus.SKIPPED, detail)

    private fun stepFail(detail: String?) {
        updateCurrent(StepStatus.FAILED, detail)
        reportProgress(finished = true)
    }

    private fun finishProgress() = reportProgress(finished = true)

    private fun updateCurrent(status: StepStatus, detail: String?) {
        if (currentStepIndex in stepStates.indices) {
            stepStates[currentStepIndex] =
                stepStates[currentStepIndex].copy(status = status, detail = detail)
            reportProgress(finished = false)
        }
    }

    private fun reportProgress(finished: Boolean) {
        gitSyncEvents.reportProgress(GitSyncProgress(stepStates.toList(), finished))
    }

    private sealed class MergeOutcome {
        object NoRemoteBranch : MergeOutcome()
        object Clean : MergeOutcome()
        data class Conflicting(
            val preMergeHead: String?,
            val conflicts: List<GitConflict>,
        ) : MergeOutcome()
    }

    /**
     * Fetch the remote branch and merge it with the default 3-way strategy.
     * With the v2 one-file-per-task layout, edits on different devices touch
     * different files and merge cleanly; a conflict means both sides changed
     * the same file (usually the same task).
     *
     * If the remote branch doesn't exist yet (first push scenario), the merge
     * is skipped. On unexpected failure the merge is skipped as well and the
     * push is attempted anyway (same tolerance as the previous pull logic).
     */
    private fun mergeRemote(git: Git): MergeOutcome {
        val branchName = getBranchName()
        return try {
            val remoteName = "refs/remotes/origin/$branchName"
            tag().i("Fetching origin...")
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
            tag().i("Merging $remoteName (resolve strategy)")
            val result = git.merge()
                .include(remoteRef.objectId)
                .setStrategy(MergeStrategy.RESOLVE)
                .call()
            if (result.mergeStatus == MergeResult.MergeStatus.CONFLICTING) {
                val conflicts = readConflicts(git)
                tag().w("Merge conflicting: ${conflicts.map { it.path }}")
                MergeOutcome.Conflicting(preMergeHead, conflicts)
            } else {
                tag().i("Merge status: ${result.mergeStatus}")
                MergeOutcome.Clean
            }
        } catch (e: Exception) {
            tag().w(e, "Merge failed, will attempt to export and push anyway")
            MergeOutcome.Clean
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
     * Checkout the target branch, creating it from origin if it doesn't exist locally.
     */
    private fun checkoutBranch(git: Git) {
        val branchName = getBranchName()
        try {
            tag().i("Checking local branch %s", branchName)
            val existing: Ref? = git.repository.exactRef("refs/heads/$branchName")
            if (existing == null) {
                tag().i("Local branch %s not found, checking remote...", branchName)
                // Branch doesn't exist locally, try to track from remote
                val remoteBranch = "origin/$branchName"
                val remoteRef = git.repository.resolve(remoteBranch)
                if (remoteRef != null) {
                    tag().i("Creating local branch %s tracking %s", branchName, remoteBranch)
                    git.checkout()
                        .setCreateBranch(true)
                        .setName(branchName)
                        .setStartPoint(remoteBranch)
                        .call()
                } else {
                    // Neither local nor remote branch exists, create a new orphan branch
                    tag().i("Neither local nor remote branch exists, creating new branch %s", branchName)
                    git.checkout()
                        .setCreateBranch(true)
                        .setName(branchName)
                        .call()
                }
            } else {
                tag().i("Checking out existing local branch %s", branchName)
                git.checkout()
                    .setName(branchName)
                    .call()
            }
            tag().i("Branch checkout complete: %s", branchName)
        } catch (e: Exception) {
            tag().e(e, "Branch checkout failed for %s", branchName)
        }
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
