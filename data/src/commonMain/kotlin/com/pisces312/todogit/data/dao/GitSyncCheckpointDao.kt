package com.pisces312.todogit.data.dao

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Upsert
import com.pisces312.todogit.data.entity.GitSyncCheckpoint

@Dao
interface GitSyncCheckpointDao {
    @Query("SELECT * FROM git_sync_checkpoint WHERE branch = :branch")
    suspend fun get(branch: String): GitSyncCheckpoint?

    @Query("SELECT * FROM git_sync_checkpoint WHERE pending = 1")
    suspend fun pending(): GitSyncCheckpoint?

    @Upsert
    suspend fun put(checkpoint: GitSyncCheckpoint)

    @Query("UPDATE git_sync_checkpoint SET pending = 0, baseCommit = NULL, reconcile = 0 WHERE pending = 1")
    suspend fun discardPending()

    @Query("DELETE FROM git_sync_checkpoint")
    suspend fun clear()
}
