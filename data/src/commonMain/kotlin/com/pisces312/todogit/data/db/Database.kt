package com.pisces312.todogit.data.db

import androidx.room3.AutoMigration
import androidx.room3.ConstructedBy
import androidx.room3.Database
import androidx.room3.RoomDatabase
import androidx.room3.RoomDatabaseConstructor
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import com.pisces312.todogit.data.dao.AlarmDao
import com.pisces312.todogit.data.dao.ApiDao
import com.pisces312.todogit.data.dao.Astrid2ContentProviderDao
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.dao.CompletionDao
import com.pisces312.todogit.data.dao.DeletionDao
import com.pisces312.todogit.data.dao.DirtyDao
import com.pisces312.todogit.data.dao.FilterDao
import com.pisces312.todogit.data.dao.GitSyncCheckpointDao
import com.pisces312.todogit.data.dao.GoogleTaskDao
import com.pisces312.todogit.data.dao.LocationDao
import com.pisces312.todogit.data.dao.METADATA_CATEGORY_TAG
import com.pisces312.todogit.data.dao.MetadataDao
import com.pisces312.todogit.data.dao.NotificationDao
import com.pisces312.todogit.data.dao.PrincipalDao
import com.pisces312.todogit.data.dao.TagDao
import com.pisces312.todogit.data.dao.TagDataDao
import com.pisces312.todogit.data.dao.TaskAttachmentDao
import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.data.dao.TaskListMetadataDao
import com.pisces312.todogit.data.dao.UpgraderDao
import com.pisces312.todogit.data.dao.UserActivityDao
import com.pisces312.todogit.data.entity.Alarm
import com.pisces312.todogit.data.entity.Attachment
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.data.entity.CaldavCalendar
import com.pisces312.todogit.data.entity.CaldavTask
import com.pisces312.todogit.data.entity.Filter
import com.pisces312.todogit.data.entity.Geofence
import com.pisces312.todogit.data.entity.GitSyncCheckpoint
import com.pisces312.todogit.data.entity.Notification
import com.pisces312.todogit.data.entity.Place
import com.pisces312.todogit.data.entity.Principal
import com.pisces312.todogit.data.entity.PrincipalAccess
import com.pisces312.todogit.data.entity.MetadataSyncState
import com.pisces312.todogit.data.entity.MetadataTombstone
import com.pisces312.todogit.data.entity.Tag
import com.pisces312.todogit.data.entity.TagData
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.data.entity.TaskAttachment
import com.pisces312.todogit.data.entity.TaskDirtyVersion
import com.pisces312.todogit.data.entity.TaskListMetadata
import com.pisces312.todogit.data.entity.UserActivity

@Database(
    entities = [
        Notification::class,
        TagData::class,
        MetadataSyncState::class,
        MetadataTombstone::class,
        UserActivity::class,
        TaskAttachment::class,
        TaskListMetadata::class,
        Task::class,
        Alarm::class,
        Place::class,
        Geofence::class,
        Tag::class,
        Filter::class,
        CaldavCalendar::class,
        CaldavTask::class,
        CaldavAccount::class,
        Principal::class,
        PrincipalAccess::class,
        Attachment::class,
        TaskDirtyVersion::class,
        GitSyncCheckpoint::class,
    ],
    autoMigrations = [
        AutoMigration(from = 83, to = 84, spec = AutoMigrate83to84::class),
        AutoMigration(from = 88, to = 89, spec = AutoMigrate88to89::class),
        AutoMigration(from = 91, to = 92),
        AutoMigration(from = 93, to = 94, spec = AutoMigrate93to94::class),
    ],
    version = 100
)
@ConstructedBy(DatabaseConstructor::class)
abstract class Database : RoomDatabase() {
    abstract fun notificationDao(): NotificationDao
    abstract fun tagDataDao(): TagDataDao
    abstract fun userActivityDao(): UserActivityDao
    abstract fun taskAttachmentDao(): TaskAttachmentDao
    abstract fun taskListMetadataDao(): TaskListMetadataDao
    abstract fun alarmDao(): AlarmDao
    abstract fun locationDao(): LocationDao
    abstract fun tagDao(): TagDao
    abstract fun googleTaskDao(): GoogleTaskDao
    abstract fun filterDao(): FilterDao
    abstract fun taskDao(): TaskDao
    abstract fun gitMirrorDao(): com.pisces312.todogit.data.dao.GitMirrorDao
    abstract fun gitSyncCheckpointDao(): GitSyncCheckpointDao
    abstract fun dirtyDao(): DirtyDao
    abstract fun caldavDao(): CaldavDao
    abstract fun deletionDao(): DeletionDao
    abstract fun contentProviderDao(): Astrid2ContentProviderDao
    abstract fun apiDao(): ApiDao
    abstract fun upgraderDao(): UpgraderDao
    abstract fun principalDao(): PrincipalDao
    abstract fun completionDao(): CompletionDao
    abstract fun metadataDao(): MetadataDao

    /** @return human-readable database name for debugging
     */
    override fun toString(): String {
        return "DB:$name"
    }

    val name: String
        get() = NAME

    companion object {
        const val NAME = "database"

        val TASK_DIRTY_TRIGGER = """
            CREATE TRIGGER IF NOT EXISTS task_dirty_after_insert
            AFTER INSERT ON caldav_tasks
            WHEN (
              SELECT cda_account_type
              FROM caldav_lists
              INNER JOIN caldav_accounts ON cda_uuid = cdl_account
              WHERE cdl_uuid = NEW.cd_calendar
            ) IS NOT ${CaldavAccount.TYPE_LOCAL}
            BEGIN
              INSERT OR IGNORE INTO task_dirty (caldav_task_id, dirty_version, synced_version)
              VALUES (NEW.cd_id, 1, 0);
            END
        """.trimIndent()

        val TAG_METADATA_STATE_CLEANUP_TRIGGER = """
            CREATE TRIGGER IF NOT EXISTS tag_metadata_state_cleanup
            AFTER DELETE ON tagdata
            BEGIN
              DELETE FROM metadata_sync_state WHERE category = '$METADATA_CATEGORY_TAG' AND local_id = OLD._id;
            END
        """.trimIndent()

        val CALLBACK = object : RoomDatabase.Callback() {
            override suspend fun onOpen(connection: SQLiteConnection) {
                connection.execSQL(TASK_DIRTY_TRIGGER)
                connection.execSQL(TAG_METADATA_STATE_CLEANUP_TRIGGER)
            }
        }
    }
}

@Suppress("KotlinNoActualForExpect", "NO_ACTUAL_FOR_EXPECT")
expect object DatabaseConstructor : RoomDatabaseConstructor<com.pisces312.todogit.data.db.Database> {
    override fun initialize(): com.pisces312.todogit.data.db.Database
}
