package com.pisces312.todogit.data.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Query
import androidx.room3.Transaction
import co.touchlab.kermit.Logger
import com.pisces312.todogit.data.db.SuspendDbUtils.chunkedMap
import com.pisces312.todogit.data.db.SuspendDbUtils.eachChunk
import com.pisces312.todogit.data.db.Database
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.data.entity.CaldavCalendar

@Dao
abstract class DeletionDao(private val database: Database) {
    @Query("DELETE FROM tasks WHERE _id IN(:ids)")
    internal abstract suspend fun deleteTasks(ids: List<Long>)

    suspend fun hasRecurringAncestors(ids: List<Long>): List<Long> =
            ids.chunkedMap { internalHasRecurringAncestors(it) }

    @Query("""
WITH RECURSIVE recursive_tasks (descendent, parent, recurring) AS (
    SELECT _id, parent, 0
    FROM tasks
    WHERE _id IN (:ids)
      AND parent > 0
    UNION ALL
    SELECT recursive_tasks.descendent,
           tasks.parent,
           CASE
               WHEN recursive_tasks.recurring THEN 1
               WHEN recurrence IS NOT NULL AND recurrence != '' AND completed = 0 THEN 1
               ELSE 0
               END
    FROM tasks
             INNER JOIN recursive_tasks ON recursive_tasks.parent = _id
)
SELECT DISTINCT(descendent)
FROM recursive_tasks
WHERE recurring = 1
    """)
    abstract suspend fun internalHasRecurringAncestors(ids: List<Long>): List<Long>

    @Transaction
    open suspend fun delete(
        ids: List<Long>,
        cleanup: suspend (List<Long>) -> Unit,
    ) {
        Logger.d("DeletionDao") { "delete ids=$ids" }
        ids.eachChunk { deleteTasks(it) }
        cleanup(ids)
    }

    @Query("UPDATE tasks "
            + "SET modified = (strftime('%s','now')*1000), deleted = (strftime('%s','now')*1000) "
            + "WHERE _id IN(:ids)")
    internal abstract suspend fun markDeletedInternal(ids: List<Long>)

    @Transaction
    open suspend fun markDeleted(
        ids: Iterable<Long>,
        cleanup: suspend (List<Long>) -> Unit,
    ) {
        Logger.d("DeletionDao") { "markDeleted ids=$ids" }
        ids.eachChunk {
            markDeletedInternal(it)
            database.dirtyDao().setDirty(it)
        }
        cleanup(ids.toList())
    }

    @Query("SELECT cd_task FROM caldav_tasks WHERE cd_calendar = :calendar AND cd_deleted = 0")
    internal abstract suspend fun getActiveCaldavTasks(calendar: String): List<Long>

    @Delete
    internal abstract suspend fun deleteCaldavCalendar(caldavCalendar: CaldavCalendar)

    @Query("DELETE FROM caldav_tasks WHERE cd_calendar = :calendar")
    internal abstract suspend fun deleteListLinks(calendar: String)

    @Transaction
    open suspend fun delete(caldavCalendar: CaldavCalendar) {
        Logger.d("DeletionDao") { "deleting $caldavCalendar" }
        deleteListLinks(caldavCalendar.uuid!!)
        deleteCaldavCalendar(caldavCalendar)
    }

    @Query("SELECT * FROM caldav_lists WHERE cdl_account = :account")
    abstract suspend fun getCalendars(account: String): List<CaldavCalendar>

    @Delete
    internal abstract suspend fun deleteCaldavAccount(caldavAccount: CaldavAccount)

    @Query("""
        DELETE FROM tasks WHERE _id IN (
            SELECT _id FROM tasks 
                INNER JOIN caldav_tasks ON _id = cd_task
                INNER JOIN caldav_lists ON cdl_uuid = cd_calendar
                INNER JOIN caldav_accounts ON cdl_account = cda_uuid
                WHERE cda_account_type == ${CaldavAccount.TYPE_LOCAL} AND deleted > 0 AND cd_deleted = 0)
    """)
    abstract suspend fun purgeDeleted()

    @Transaction
    open suspend fun delete(
        caldavAccount: CaldavAccount,
        cleanup: suspend (List<Long>) -> Unit,
    ): List<CaldavCalendar> {
        Logger.d("DeletionDao") { "deleting $caldavAccount" }
        val calendars = getCalendars(caldavAccount.uuid!!)
        for (calendar in calendars) {
            delete(getActiveCaldavTasks(calendar.uuid!!), cleanup)
            deleteCaldavCalendar(calendar)
        }
        deleteCaldavAccount(caldavAccount)
        return calendars
    }

    @Query("""
        SELECT CASE
            WHEN deleted > 0 THEN 1
            ELSE 0
        END
        FROM tasks
        WHERE _id = :task
    """)
    abstract suspend fun isDeleted(task: Long): Boolean
}
