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
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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

    private fun recreateDatabase() {
        db.close()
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
        whenever(refCaldav.getTasks(org.mockito.kotlin.any<Long>())).thenReturn(emptyList())
        whenever(refAlarms.getAlarms(org.mockito.kotlin.any<Long>())).thenReturn(emptyList())
        whenever(refGeo.getGeofencesForTask(org.mockito.kotlin.any<Long>())).thenReturn(emptyList())
        whenever(refTags.getTagDataForTask(org.mockito.kotlin.any<Long>())).thenReturn(emptyList())
        whenever(refComments.getComments(org.mockito.kotlin.any<Long>())).thenReturn(emptyList())
        whenever(refAttach.getAttachmentsForTask(org.mockito.kotlin.any<Long>())).thenReturn(emptyList())
        whenever(refAttach.getAttachments(org.mockito.kotlin.any<Long>())).thenReturn(emptyList())
        whenever(refCaldav.getTasks(10L)).thenReturn(
            listOf(com.pisces312.todogit.data.entity.CaldavTask(task = 10L, calendar = listUuid, remoteId = "device-A-cd-id"))
        )
        whenever(refTags.getTagDataForTask(10L)).thenReturn(listOf(TagData(id = 1L, remoteId = tagUuid, name = tagName, color = 0x336699, order = 4)))
        whenever(refAlarms.getAlarms(10L)).thenReturn(emptyList())
        whenever(refGeo.getGeofencesForTask(10L)).thenReturn(emptyList())
        whenever(refComments.getComments(10L)).thenReturn(emptyList())
        whenever(refAttach.getAttachmentsForTask(10L)).thenReturn(emptyList())
        whenever(refAttach.getAttachments(10L)).thenReturn(emptyList())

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

    @Test
    fun `task uuid is immutable across content edits even if caller passes a different uuid`() = runTest {
        val id = db.taskDao().createNew(Task(title = "初始标题"))
        val original = db.taskDao().fetch(id)!!
        val uuid = original.remoteId!!
        assertTrue(!Task.isUuidEmpty(uuid))

        // Normal content edits
        original.title = "改了标题"
        original.notes = "改了备注"
        original.priority = 3
        original.dueDate = 123456789L
        assertTrue(db.taskDao().update(original, updateTimestamp = false, markDirty = false))
        assertEquals(uuid, db.taskDao().fetch(id)!!.remoteId)

        // Hostile / buggy caller passing a brand-new remoteId or NO_UUID on an existing row id
        db.taskDao().update(original.copy(remoteId = UUIDHelper.newUUID(), title = "再次改名"), original = original)
        assertEquals(uuid, db.taskDao().fetch(id)!!.remoteId)

        db.taskDao().update(original.copy(remoteId = Task.NO_UUID), updateTimestamp = false)
        assertEquals(uuid, db.taskDao().fetch(id)!!.remoteId)

        // Batch update path (CompletionDao uses taskDao.updateInternal(List))
        db.taskDao().updateInternal(listOf(original.copy(completionDate = 999L, remoteId = UUIDHelper.newUUID())))
        val afterBatch = db.taskDao().fetch(id)!!
        assertEquals(uuid, afterBatch.remoteId)
        assertEquals(999L, afterBatch.completionDate)
    }

    @Test
    fun `single self-contained task json creates complete new task by new uuid without other files and round trips byte identical`() = runTest {
        val listUuid = "list-self-contained"
        val taskUuid = "task-self-contained-uuid"
        val tagUuid = "tag-self-contained-uuid"
        val placeUid = "place-self-contained-uuid"
        val fileUuid = "file-self-contained-uuid"
        val commentUuid = "comment-self-contained-uuid"

        importList(listUuid, "出行清单")
        db.tagDataDao().insert(
            TagData(remoteId = tagUuid, name = "旅行", color = 0x123456, tagOrdering = "[]", icon = "flight", order = 5)
        )
        db.locationDao().insert(
            com.pisces312.todogit.data.entity.Place(
                uid = placeUid,
                name = "机场",
                address = "北京市朝阳区",
                latitude = 40.08,
                longitude = 116.58,
                radius = 300,
                color = 99,
                icon = "airport",
                order = 2,
            )
        )
        val taskId = db.taskDao().createNew(
            Task(
                title = "去机场",
                notes = "带身份证",
                priority = 2,
                dueDate = 1_700_000_000_000L,
                hideUntil = 1_699_999_000_000L,
                creationDate = 1_600_000_000_000L,
                modificationDate = 1_650_000_000_000L,
                completionDate = 0L,
                deletionDate = 0L,
                estimatedSeconds = 1800,
                elapsedSeconds = 60,
                timerStart = 0L,
                ringFlags = 5,
                reminderLast = 1_640_000_000_000L,
                reminderDismissed = 7L,
                recurrence = "RRULE:FREQ=WEEKLY",
                repeatFrom = 1,
                calendarURI = "content://calendar/events/42",
                remoteId = taskUuid,
                isCollapsed = true,
                order = 17L,
                readOnly = false,
            )
        )
        val storedTask = db.taskDao().fetch(taskId)!!
        db.caldavDao().insert(com.pisces312.todogit.data.entity.CaldavTask(task = taskId, calendar = listUuid))
        db.tagDao().insert(storedTask, listOf(db.tagDataDao().getByUuid(tagUuid)!!))
        db.alarmDao().insert(
            listOf(
                com.pisces312.todogit.data.entity.Alarm(task = taskId, time = 111L, type = 0, repeat = 0, interval = 0),
                com.pisces312.todogit.data.entity.Alarm(task = taskId, time = 222L, type = 1, repeat = 3, interval = 60L),
            )
        )
        db.locationDao().insert(
            com.pisces312.todogit.data.entity.Geofence(task = taskId, place = placeUid, isArrival = true, isDeparture = false)
        )
        db.userActivityDao().insert(
            com.pisces312.todogit.data.entity.UserActivity(
                remoteId = commentUuid, message = "已订票", picture = "", targetId = taskUuid, created = 1_630_000_000_000L
            )
        )
        db.taskAttachmentDao().insert(
            com.pisces312.todogit.data.entity.TaskAttachment(remoteId = fileUuid, name = "ticket.pdf", uri = "attachments/ticket.pdf")
        )
        val fileRow = db.taskAttachmentDao().getAttachment(fileUuid)!!
        db.taskAttachmentDao().insert(listOf(com.pisces312.todogit.data.entity.Attachment(task = taskId, fileId = fileRow.id!!, attachmentUid = fileUuid)))

        val freshTaskA = db.taskDao().fetch(taskId)!!
        val jsonA = dbExporter.buildTaskJson(freshTaskA)
        val jsonObjA = kotlinx.serialization.json.Json.parseToJsonElement(jsonA).jsonObject

        // All Task serialized fields must be explicitly present in the JSON (encodeDefaults = true)
        val taskObj = jsonObjA["task"]!!.jsonObject
        val expectedTaskKeys = setOf(
            "title", "priority", "dueDate", "hideUntil", "creationDate", "modificationDate",
            "completionDate", "deletionDate", "notes", "estimatedSeconds", "elapsedSeconds",
            "timerStart", "ringFlags", "reminderLast", "reminderDismissed", "recurrence",
            "repeatFrom", "calendarURI", "remoteId", "isCollapsed", "order", "readOnly",
        )
        assertEquals(expectedTaskKeys, taskObj.keys)
        for (key in listOf("alarms", "geofences", "places", "tags", "tagDefinitions", "comments", "attachments", "attachmentFiles")) {
            assertTrue("Expected top-level self-contained key $key", jsonObjA.containsKey(key))
        }

        // Move to a completely fresh "Device B" database; import ONLY this one JSON file (no list/tag/place file import!)
        recreateDatabase()
        assertTrue(importer.importTaskFile(jsonA, expectedUuid = taskUuid))

        val imported = db.taskDao().fetch(taskUuid)!!
        assertEquals(taskUuid, imported.remoteId)
        assertEquals("去机场", imported.title)
        assertEquals("带身份证", imported.notes)
        assertEquals(1_600_000_000_000L, imported.creationDate)
        assertEquals(1_650_000_000_000L, imported.modificationDate)
        assertEquals(listUuid, db.caldavDao().getTasks(imported.id).single { !it.isDeleted() }.calendar)
        assertEquals(tagUuid, db.tagDataDao().getByUuid(tagUuid)!!.remoteId)
        assertEquals("旅行", db.tagDataDao().getByUuid(tagUuid)!!.name)
        assertEquals(tagUuid, db.tagDao().getTagsForTask(imported.id).single().tagUid)
        assertEquals(placeUid, db.locationDao().getByUid(placeUid)!!.uid)
        assertEquals(2, db.alarmDao().getAlarms(imported.id).size)
        assertEquals(1, db.locationDao().getGeofencesForTask(imported.id).size)
        assertEquals(1, db.userActivityDao().getComments(imported.id).size)
        assertEquals(1, db.taskAttachmentDao().getAttachmentsForTask(imported.id).size)
        assertEquals("ticket.pdf", db.taskAttachmentDao().getAttachment(fileUuid)!!.name)

        // Byte-identical re-export on Device B (no ping-pong)
        assertEquals(jsonA, dbExporter.buildTaskJson(imported))
    }

    @Test
    fun `subtask json imported before parent resolves parentUuid via applyParentLinks and round trips`() = runTest {
        val parentUuid = "parent-uuid-900"
        val childUuid = "child-uuid-901"
        val parentTask = Task(title = "父任务", remoteId = parentUuid, creationDate = 100L, modificationDate = 200L)
        val parentJson = dbExporter.buildTaskJson(parentTask)

        val childTask = Task(title = "子任务", remoteId = childUuid, creationDate = 101L, modificationDate = 201L)
        val childJsonWithParent = TaskBackup(task = childTask, parentUuid = parentUuid).let {
            kotlinx.serialization.json.Json {
                prettyPrint = true; prettyPrintIndent = "  "; encodeDefaults = true; explicitNulls = true
            }.encodeToString(TaskBackup.serializer(), it)
        }

        assertTrue(importer.importTaskFile(childJsonWithParent, expectedUuid = childUuid))
        assertEquals(0L, db.taskDao().fetch(childUuid)!!.parent) // parent row not imported yet

        assertTrue(importer.importTaskFile(parentJson, expectedUuid = parentUuid))
        importer.applyParentLinks(listOf(childUuid to parentUuid))

        val childInDb = db.taskDao().fetch(childUuid)!!
        val parentInDb = db.taskDao().fetch(parentUuid)!!
        assertEquals(parentInDb.id, childInDb.parent)
        assertEquals(parentUuid, dbExporter.buildTaskJson(childInDb).let { kotlinx.serialization.json.Json.parseToJsonElement(it).jsonObject["parentUuid"]?.jsonPrimitive?.content })

        // Unparenting via JSON without parentUuid sets parent back to 0 (no stale parent kept)
        val rootChildJson = kotlinx.serialization.json.Json {
            prettyPrint = true; prettyPrintIndent = "  "; encodeDefaults = true; explicitNulls = true
        }.encodeToString(TaskBackup.serializer(), TaskBackup(task = childInDb))
        assertTrue(importer.importTaskFile(rootChildJson, expectedUuid = childUuid))
        assertEquals(0L, db.taskDao().fetch(childUuid)!!.parent)
        assertTrue("parentUuid" !in kotlinx.serialization.json.Json.parseToJsonElement(dbExporter.buildTaskJson(db.taskDao().fetch(childUuid)!!)).jsonObject)
        assertTrue(parentJson.contains(parentUuid))
    }

    @Test
    fun `tombstone import overwrites full task fields and keeps exact timestamps and round trips byte identical`() = runTest {
        val uuid = "tombstone-uuid-77"
        val id = db.taskDao().createNew(Task(title = "旧标题", remoteId = uuid, creationDate = 10L, modificationDate = 20L))
        val remoteDeleted = db.taskDao().fetch(id)!!.copy(
            title = "删除前改过的新标题",
            notes = "最后备注",
            deletionDate = 30L,
            modificationDate = 30L,
        )
        val tombJson = dbExporter.buildTaskJson(remoteDeleted)

        assertTrue(importer.importTaskFile(tombJson, expectedUuid = uuid))
        val local = db.taskDao().fetch(uuid)!!
        assertEquals("删除前改过的新标题", local.title)
        assertEquals("最后备注", local.notes)
        assertEquals(30L, local.deletionDate)
        assertEquals(30L, local.modificationDate)
        assertEquals(uuid, local.remoteId)
        assertEquals(tombJson, dbExporter.buildTaskJson(local))
    }
}
