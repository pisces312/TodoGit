package com.pisces312.todogit.data.dao

import androidx.room3.Dao
import androidx.room3.Transaction
import co.touchlab.kermit.Logger
import com.pisces312.todogit.data.db.Database
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.time.DateTimeUtils2.currentTimeMillis

@Dao
abstract class CompletionDao(private val db: Database) {
    @Transaction
    open suspend fun complete(
        tasks: List<Task>,
        completionDate: Long,
        afterSave: suspend (List<Task>) -> Unit,
    ) {
        Logger.d("CompletionDao") { "complete tasks=$tasks completionDate=$completionDate" }
        val modified = currentTimeMillis()
        val updated = tasks
            .map {
                it.copy(
                    completionDate = completionDate,
                    modificationDate = modified,
                )
            }
        db.alarmDao().deleteSnoozed(tasks.map { it.id })
        db.taskDao().updateInternal(updated)
        db.dirtyDao().setDirty(tasks.map { it.id })
        afterSave(updated)
    }
}