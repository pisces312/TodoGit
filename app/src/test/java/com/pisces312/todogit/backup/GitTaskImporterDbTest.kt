package com.pisces312.todogit.backup

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import com.pisces312.todogit.data.UUIDHelper
import com.pisces312.todogit.data.db.Database
import com.pisces312.todogit.data.entity.CaldavCalendar
import com.pisces312.todogit.data.entity.Tag
import com.pisces312.todogit.data.entity.TagData
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.service.TaskDeleter

@RunWith(RobolectricTestRunner::class)
class GitTaskImporterDbTest {
    private lateinit var db: Database
    private lateinit var importer: GitTaskImporter
    private lateinit var dbExporter: GitJsonExporter
    private val taskDeleter: TaskDeleter = mock()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, Database::class.java)
            .fallbackToDestructiveMigration(dropAllTables = true)
            .addCallback(Database.CALLBACK)
            .setDriver(AndroidSQLiteDriver())
            .build()
        importer = GitTaskImporter(
            database = db,
            taskDao = db.taskDao(),
            caldavDao = db.caldavDao(),
            alarmDao = db.alarmDao(),
            locationDao = db.locationDao(),
            tagDao = db.tagDao(),
            tagDataDao = db.tagDataDao(),
            userActivityDao = db.userActivityDao(),
            taskAttachmentDao = db.taskAttachmentDao(),
            taskDeleter = taskDeleter,
        )
        dbExporter = dbExporter()
    }

    private fun dbExporter(): GitJsonExporter = GitJsonExporter(
        tagDataDao = db.tagDataDao(),
        taskDao = db.taskDao(),
        userActivityDao = db.userActivityDao(),
        alarmDao = db.alarmDao(),
        locationDao = db.locationDao(),
        filterDao = db.filterDao(),
        taskAttachmentDao = db.taskAttachmentDao(),
        caldavDao = db.caldavDao(),
        taskListMetadataDao = db.taskListMetadataDao(),
    )

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun importList(listUuid: String, name: String) {
        val list = CaldavCalendar(id = 0L, uuid = listUuid, name = name, account = "account-of-device-A")
        assertTrue(importer.importListFile(dbExporter.buildListJson(list)))
    }

    @Test
    fun `taskDao createNew and update always persist a non-empty uuid`() = runTest {
        val taskDao = db.taskDao()
        val t1 = Task(title = "T1", remoteId = null)
        val id1 = taskDao.createNew(t1)
        val stored1 = taskDao.fetch(id1)!!
        assertTrue(!stored1.remoteId.isNullOrBlank() && stored1.remoteId != Task.NO_UUID)

        val t2 = Task(title = "T2", remoteId = Task.NO_UUID)
        val id2 = taskDao.createNew(t2)
        val stored2 = taskDao.fetch(id2)!!
        assertTrue(!stored2.remoteId.isNullOrBlank() && stored2.remoteId != Task.NO_UUID)
        assertNotEquals(stored1.remoteId, stored2.remoteId)

        // Corrupt remoteId in memory then save through update -> must heal to a real uuid
        stored2.remoteId = null
        taskDao.update(stored2, updateTimestamp = false, markDirty = false)
        val reloaded2 = taskDao.fetch(id2)!!
        assertTrue(!reloaded2.remoteId.isNullOrBlank() && reloaded2.remoteId != Task.NO_UUID)
    }

    @Test
    fun `imported task stores exact uuid and exact tagUid and round trips byte identically on device B`() = runTest {
        val tagUuid = "tag-uuid-work-1"
        val taskUuid = "task-uuid-100"
        val listUuid = "list-uuid-family"
        val tagName = "工作"

        importList(listUuid, "家庭清单")
        val tagJson = dbExporter.buildTagJson(TagData(id = 1L, remoteId = tagUuid, name = tagName, color = 0x336699, order = 4))
        assertTrue(importer.importTagFile(tagJson))

        // Build Device A task JSON with an exporter over canonical (Device A) children
        val refCaldav: com.pisces312.todogit.data.dao.CaldavDao = mock()
        val refTags: com.pisces312.todogit.data.dao.TagDataDao = mock()
        val refAlarms: com.pisces312.todogit.data.dao.AlarmDao = mock()
        val refGeo: com.pisces312.todogit.data.dao.LocationDao = mock()
        val refComments: com.pisces312.todogit.data.dao.UserActivityDao = mock()
        val refAttach: com.pisces312.todogit.data.dao.TaskAttachmentDao = mock()
        val refTasks: com.pisces312.todogit.data.dao.TaskDao = mock()
        whenever(refCaldav.getTasks(10L)).thenReturn(
            listOf(com.pisces312.todogit.data.entity.CaldavTask(task = 10L, calendar = listUuid, remoteId = "device-A-cd-id"))
        )
        whenever(refTags.getTagDataForTask(10L)).thenReturn(listOf(TagData(id = 1L, remoteId = tagUuid, name = tagName, color = 0x336699, order = 4)))
        whenever(refAlarms.getAlarms(10L)).thenReturn(emptyList())
        whenever(refGeo.getGeofencesForTask(10L)).thenReturn(emptyList())
        whenever(refComments.getComments(10L)).thenReturn(emptyList())
        whenever(refAttach.getAttachmentsForTask(10L)).thenReturn(emptyList())

        val refExporter = GitJsonExporter(
            tagDataDao = refTags,
            taskDao = refTasks,
            userActivityDao = refComments,
            alarmDao = refAlarms,
            locationDao = refGeo,
            filterDao = mock(),
            taskAttachmentDao = refAttach,
            caldavDao = refCaldav,
            taskListMetadataDao = mock(),
        )
        val deviceATask = Task(id = 10L, title = "交报告", remoteId = taskUuid, creationDate = 111L, modificationDate = 222L)
        val deviceAJson = refExporter.buildTaskJson(deviceATask)

        // Device B imports tag + task
        assertTrue(importer.importTaskFile(deviceAJson, expectedUuid = taskUuid))

        // 1. Exact task UUID persisted into tasks.remoteId
        val imported = db.taskDao().fetch(taskUuid)
        assertNotNull(imported)
        assertEquals(taskUuid, imported!!.remoteId)
        assertEquals(222L, imported.modificationDate) // exact remote timestamp, not wall clock now

        // 2. Exact tag UUID persisted into tagdata.remoteId and tags.tag_uid
        val storedTag = db.tagDataDao().getByUuid(tagUuid)
        assertNotNull(storedTag)
        assertEquals(tagUuid, storedTag!!.remoteId)
        val crossRefs = db.tagDao().getTagsForTask(imported.id)
        assertEquals(1, crossRefs.size)
        assertEquals(tagUuid, crossRefs[0].tagUid)

        // 3. Re-export on Device B must be byte-identical to Device A JSON
        val deviceBJson = dbExporter.buildTaskJson(imported)
        assertEquals(deviceAJson, deviceBJson)

        // 4. Tag rename on remote (same UUID) updates existing tag instead of creating a name-based duplicate
        val renamedTagJson = dbExporter.buildTagJson(TagData(remoteId = tagUuid, name = "办公", color = 0x336699, order = 4))
        assertTrue(importer.importTagFile(renamedTagJson))
        assertEquals(1, db.tagDataDao().getAll().size)
        assertEquals("办公", db.tagDataDao().getByUuid(tagUuid)!!.name)
        val renamedCrossRef = db.tagDao().getTagsForTask(imported.id)
        assertEquals(1, renamedCrossRef.size)
        assertEquals(tagUuid, renamedCrossRef[0].tagUid)
        assertEquals("办公", renamedCrossRef[0].name)
    }

    @Test
    fun `tasks with identical titles are never matched by name and same-name tags converge by uuid`() = runTest {
        val localTag = db.tagDataDao().getOrCreateTag("购物")
        val localTagUuid = localTag.remoteId!!
        val localTask = Task(title = "买牛奶", remoteId = UUIDHelper.newUUID(), modificationDate = 500L)
        val localTaskId = db.taskDao().createNew(localTask)
        val localTaskInDb = db.taskDao().fetch(localTaskId)!!
        db.tagDao().insert(localTaskInDb, listOf(localTag))

        val remoteTagUuid = "remote-tag-uuid-shopping"
        val remoteTaskUuid = "remote-task-uuid-milk"
        val remoteTagJson = dbExporter.buildTagJson(TagData(remoteId = remoteTagUuid, name = "购物"))
        val remoteTask = Task(
            id = 999L,
            title = "买牛奶",
            remoteId = remoteTaskUuid,
            creationDate = 1000L,
            modificationDate = 2000L,
        )

        assertTrue(importer.importTagFile(remoteTagJson))
        // Import remote task (listUuid omitted -> falls back to local list; tags carries tagUid)
        val payload = kotlinx.serialization.json.Json {
            prettyPrint = true
            prettyPrintIndent = "  "
            ignoreUnknownKeys = true
        }.encodeToString(
            TaskBackup.serializer(),
            TaskBackup(task = remoteTask, tags = listOf(Tag(name = "购物", tagUid = remoteTagUuid))),
        )
        assertTrue(importer.importTaskFile(payload, expectedUuid = remoteTaskUuid))

        // Local task with same title must be untouched; remote task exists under its own UUID
        assertEquals(localTaskInDb.remoteId, db.taskDao().fetch(localTaskInDb.remoteId!!)!!.remoteId)
        val remoteRow = db.taskDao().fetch(remoteTaskUuid)
        assertNotNull(remoteRow)
        assertEquals(remoteTaskUuid, remoteRow!!.remoteId)
        assertNotEquals(localTaskId, remoteRow.id)

        // Both tasks' tags point to canonical tag UUID, no separate tag rows by name
        val tagRows = db.tagDataDao().getAll()
        assertEquals(1, tagRows.size)
        assertEquals(remoteTagUuid, tagRows[0].remoteId)
        assertNull(db.tagDataDao().getByUuid(localTagUuid))
        assertEquals(remoteTagUuid, db.tagDao().getTagsForTask(localTaskId).single().tagUid)
        assertEquals(remoteTagUuid, db.tagDao().getTagsForTask(remoteRow.id).single().tagUid)
    }

    @Test
    fun `task import without remoteId in body falls back to filename uuid and never NO_UUID`() = runTest {
        val fileUuid = "uuid-from-filename-1"
        val taskInBody = Task(title = "无ID正文", remoteId = null, modificationDate = 100L)
        val content = kotlinx.serialization.json.Json {
            prettyPrint = true
            prettyPrintIndent = "  "
            encodeDefaults = true
        }.encodeToString(TaskBackup.serializer(), TaskBackup(task = taskInBody))

        assertTrue(importer.importTaskFile(content, expectedUuid = fileUuid))
        val stored = db.taskDao().fetch(fileUuid)
        assertNotNull(stored)
        assertEquals(fileUuid, stored!!.remoteId)
        assertNull(db.taskDao().fetch(Task.NO_UUID))
    }
}
