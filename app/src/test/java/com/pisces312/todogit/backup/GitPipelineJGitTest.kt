package com.pisces312.todogit.backup

import org.eclipse.jgit.api.Git
import org.eclipse.jgit.api.MergeResult
import org.eclipse.jgit.api.ResetCommand
import org.eclipse.jgit.diff.DiffEntry
import org.eclipse.jgit.lib.Constants
import org.eclipse.jgit.treewalk.CanonicalTreeParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class GitPipelineJGitTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun Git.commitAll(author: String, message: String) {
        add().addFilepattern(".").setRenormalize(false).call()
        add().setUpdate(true).addFilepattern(".").setRenormalize(false).call()
        val st = status().call()
        if (st.hasUncommittedChanges()) {
            commit()
                .setAuthor(author, "$author@test.local")
                .setCommitter(author, "$author@test.local")
                .setMessage(message)
                .call()
        }
    }

    private fun Git.treeDiff(beforeSha: String?, afterHeadSha: String): List<DiffEntry> {
        val repo = repository
        val newTree = repo.resolve("$afterHeadSha^{tree}")!!
        val oldTree = if (beforeSha != null) repo.resolve("$beforeSha^{tree}")!! else Constants.EMPTY_TREE_ID
        return repo.newObjectReader().use { reader ->
            diff()
                .setOldTree(CanonicalTreeParser().apply { reset(reader, oldTree) })
                .setNewTree(CanonicalTreeParser().apply { reset(reader, newTree) })
                .call()
        }
    }

    private fun stageAll(git: Git) {
        git.add().addFilepattern(".").setRenormalize(false).call()
        git.add().setUpdate(true).addFilepattern(".").setRenormalize(false).call()
    }

    private fun createSeededRemote(remoteDir: File): Git {
        val git = Git.init().setDirectory(remoteDir).setInitialBranch("main").call()
        File(remoteDir, "tasks").mkdirs()
        File(remoteDir, "tasks/a.json").writeText("{\"v\":1}")
        git.commitAll("Seed", "initial")
        return git
    }

    private fun bareOrigin(bareDir: File, seedRepo: Git): String {
        val origin = Git.init().setBare(true).setDirectory(bareDir).setInitialBranch("main").call()
        origin.close()
        seedRepo.remoteAdd()
            .setName("origin")
            .setUri(org.eclipse.jgit.transport.URIish(bareDir.toURI().toString()))
            .call()
        seedRepo.push().setRemote("origin").add("refs/heads/main").call()
        return bareDir.toURI().toString()
    }

    private fun cloneRepo(uri: String, dir: File): Git =
        Git.cloneRepository().setURI(uri).setDirectory(dir).setBranch("main").call()

    @Test
    fun `stageAll stages new and physically deleted task files and hasUncommittedChanges reflects them`() {
        val seed = createSeededRemote(tmp.newFolder("seed"))
        val originUri = bareOrigin(tmp.newFolder("origin.git"), seed)
        seed.close()

        val localDir = tmp.newFolder("local")
        val git = cloneRepo(originUri, localDir)
        git.use { g ->
            // New untracked file (new local task mirrored)
            File(localDir, "tasks/new-task.json").writeText("{\"task\":1}")
            stageAll(g)
            assertTrue(g.status().call().hasUncommittedChanges())
            g.commitAll("A", "add task")

            assertFalse(g.status().call().hasUncommittedChanges())

            // Physical file deletion (local task physically removed)
            assertTrue(File(localDir, "tasks/a.json").delete())
            stageAll(g)
            val status = g.status().call()
            assertTrue(status.missing.isEmpty())
            assertEquals(setOf("tasks/a.json"), status.removed)
            assertTrue(status.hasUncommittedChanges())
        }
    }

    @Test
    fun `local commit then merge then tree diff yields only merge-introduced remote file changes`() {
        val seed = createSeededRemote(tmp.newFolder("seed2"))
        File(seed.repository.workTree, "tasks/unchanged.json").writeText("{\"u\":1}")
        seed.commitAll("Seed", "add unchanged")
        val originUri = bareOrigin(tmp.newFolder("origin2.git"), seed)
        seed.close()

        val deviceB = cloneRepo(originUri, tmp.newFolder("deviceB"))
        val deviceA = cloneRepo(originUri, tmp.newFolder("deviceA"))

        // Device B adds remote.json, modifies a.json, deletes unchanged.json (different path) -> let's modify a + add remote + delete b
        File(deviceB.repository.workTree, "tasks/remote-new.json").writeText("{\"remote\":true}")
        File(deviceB.repository.workTree, "tasks/a.json").writeText("{\"v\":2,\"from\":\"B\"}")
        File(deviceB.repository.workTree, "tasks/unchanged.json").delete()
        deviceB.commitAll("B", "device B edits")
        deviceB.push().setRemote("origin").call()

        // Device A has an uncommitted local file edit when sync starts
        File(deviceA.repository.workTree, "tasks/local-edit.json").writeText("{\"local\":true}")
        deviceA.use { git ->
            stageAll(git)
            assertTrue(git.status().call().hasUncommittedChanges())
            // 1) commit local working tree changes first
            git.commit()
                .setAuthor("A", "a@test.local")
                .setCommitter("A", "a@test.local")
                .setMessage("sync: local edits")
                .call()
            val preMergeHead = git.repository.resolve("HEAD").name

            // 2) fetch + merge RESOLVE (same sequence as mergeRemote)
            git.fetch().setRemote("origin").call()
            val remoteRef = git.repository.findRef("refs/remotes/origin/main")
            assertNotNull(remoteRef)
            val result = git.merge().include(remoteRef!!.objectId).setStrategy(org.eclipse.jgit.merge.MergeStrategy.RESOLVE).call()
            assertTrue("Expected clean merge but got ${result.mergeStatus}", result.mergeStatus.isSuccessful)

            val postHead = git.repository.resolve("HEAD").name
            // 3) diff preMergeHead..postHead should list ONLY remote-introduced changes, not local-edit.json
            val diffs = git.treeDiff(preMergeHead, postHead)
            val changedPaths = diffs.filter { it.changeType != DiffEntry.ChangeType.DELETE }.map { it.newPath }.toSet()
            val deletedPaths = diffs.filter { it.changeType == DiffEntry.ChangeType.DELETE }.map { it.oldPath }.toSet()

            assertEquals(setOf("tasks/a.json", "tasks/remote-new.json"), changedPaths)
            assertEquals(setOf("tasks/unchanged.json"), deletedPaths)
            assertTrue("tasks/local-edit.json" !in changedPaths)
            assertFalse("tasks/local-edit.json" in deletedPaths)

            // After merge, working tree still contains our local file
            assertTrue(File(deviceA.repository.workTree, "tasks/local-edit.json").exists())
        }
        deviceB.close()
    }

    @Test
    fun `conflicting merge leaves MERGE_HEAD file and reset hard to pre-merge head clears it`() {
        val seed = createSeededRemote(tmp.newFolder("seed3"))
        val originUri = bareOrigin(tmp.newFolder("origin3.git"), seed)
        seed.close()

        val deviceB = cloneRepo(originUri, tmp.newFolder("deviceB3"))
        val deviceA = cloneRepo(originUri, tmp.newFolder("deviceA3"))

        File(deviceB.repository.workTree, "tasks/a.json").writeText("{\"from\":\"remote\"}")
        deviceB.commitAll("B", "remote change")
        deviceB.push().setRemote("origin").call()

        deviceA.use { git ->
            File(deviceA.repository.workTree, "tasks/a.json").writeText("{\"from\":\"local\"}")
            git.commitAll("A", "local change")
            val preMergeHead = git.repository.resolve("HEAD").name

            git.fetch().setRemote("origin").call()
            val remoteRef = git.repository.findRef("refs/remotes/origin/main")!!
            val result = git.merge().include(remoteRef.objectId).setStrategy(org.eclipse.jgit.merge.MergeStrategy.RESOLVE).call()
            assertEquals(MergeResult.MergeStatus.CONFLICTING, result.mergeStatus)
            assertTrue(File(git.repository.directory, Constants.MERGE_HEAD).exists())

            git.reset().setMode(ResetCommand.ResetType.HARD).setRef(preMergeHead).call()
            assertFalse(File(git.repository.directory, Constants.MERGE_HEAD).exists())
            assertEquals(preMergeHead, git.repository.resolve("HEAD").name)
            assertEquals("{\"from\":\"local\"}", File(deviceA.repository.workTree, "tasks/a.json").readText())
        }
        deviceB.close()
    }

    @Test
    fun `rebuild workspace removes stale files via normal commit and push without rewriting history for other devices`() {
        val seed = createSeededRemote(tmp.newFolder("seed4"))
        File(seed.repository.workTree, "tasks/stale.json").writeText("{\"old\":true}")
        File(seed.repository.workTree, "tasks/keep.json").writeText("{\"v\":1}")
        seed.commitAll("Seed", "add stale file")
        val originUri = bareOrigin(tmp.newFolder("origin4.git"), seed)
        seed.close()

        val deviceB = cloneRepo(originUri, tmp.newFolder("deviceB4"))
        val deviceA = cloneRepo(originUri, tmp.newFolder("deviceA4"))

        deviceA.use { git ->
            // Rebuild workspace: wipe all non-hidden entries (keep .git), re-export canonical local DB state
            git.repository.workTree.listFiles()!!.filter { !it.name.startsWith(".") }.forEach { it.deleteRecursively() }
            File(deviceA.repository.workTree, "tasks").mkdirs()
            File(deviceA.repository.workTree, "tasks/keep.json").writeText("{\"v\":2,\"rebuilt\":true}")
            File(deviceA.repository.workTree, "tasks/fresh.json").writeText("{\"fresh\":true}")
            git.commitAll("A", "rebuild workspace from local database")
            val rebuildHead = git.repository.resolve("HEAD").name

            // Normal push (non-force) succeeds because rebuild committed on top of shared HEAD
            val pushResults = git.push().setRemote("origin").call().toList()
            assertTrue(pushResults.isNotEmpty() && pushResults.none { it.messages.contains("rejected", ignoreCase = true) })

            // Merge with origin (up-to-date) -> preMergeHead..postHead diff contains ONLY remote-introduced changes (none)
            git.fetch().setRemote("origin").call()
            val remoteRef = git.repository.findRef("refs/remotes/origin/main")!!
            git.merge().include(remoteRef.objectId).setStrategy(org.eclipse.jgit.merge.MergeStrategy.RESOLVE).call()
            val postHead = git.repository.resolve("HEAD").name
            assertEquals(rebuildHead, postHead) // no remote changes to apply back to local DB
            assertEquals(emptyList<DiffEntry>(), git.treeDiff(rebuildHead, postHead))

            assertFalse(File(deviceA.repository.workTree, "tasks/stale.json").exists())
            assertTrue(File(deviceA.repository.workTree, "tasks/fresh.json").exists())
        }

        // Another device on the old base pulls normally (fast-forward / clean merge) and sees stale removal + fresh files
        deviceB.use { git ->
            git.pull().setRemote("origin").call()
            assertFalse(File(deviceB.repository.workTree, "tasks/stale.json").exists())
            assertTrue(File(deviceB.repository.workTree, "tasks/fresh.json").exists())
            assertEquals("{\"v\":2,\"rebuilt\":true}", File(deviceB.repository.workTree, "tasks/keep.json").readText())
        }
    }
}
