package com.pisces312.todogit.data.entity

import androidx.room3.Entity
import androidx.room3.PrimaryKey

@Entity(tableName = "git_sync_checkpoint")
data class GitSyncCheckpoint(
    @PrimaryKey val branch: String,
    val appliedCommit: String? = null,
    val pending: Boolean = false,
    val baseCommit: String? = null,
    val reconcile: Boolean = false,
)
