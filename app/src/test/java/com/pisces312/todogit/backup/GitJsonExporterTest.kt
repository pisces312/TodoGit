package com.pisces312.todogit.backup

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import com.pisces312.todogit.data.dao.AlarmDao
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.dao.FilterDao
import com.pisces312.todogit.data.dao.LocationDao
import com.pisces312.todogit.data.dao.TagDataDao
import com.pisces312.todogit.data.dao.TaskAttachmentDao
import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.data.dao.TaskListMetadataDao
import com.pisces312.todogit.data.dao.UserActivityDao
import com.pisces312.todogit.data.entity.Alarm
import com.pisces312.todogit.data.entity.CaldavCalendar
import com.pisces312.todogit.data.entity.CaldavTask
import com.pisces312.todogit.data.entity.Geofence
import com.pisces312.todogit.data.entity.TagData
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.data.entity.UserActivity

class GitJsonExporterTest {
    private val tagDataDao: TagDataDao = mock()
    private val taskDao: TaskDao = mock()
    private val userActivityDao: UserActivityDao = mock()
    private val alarmDao: AlarmDao = mock()
    private val locationDao: LocationDao = mock()
    private val filterDao: FilterDao = mock()
    private val taskAttachmentDao: TaskAttachmentDao = mock()
    private val caldavDao: CaldavDao = mock()
    private val taskListMetadataDao: TaskListMetadataDao = mock()

    private val exporter = GitJsonExporter(
        tagDataDao = tagDataDao,
        taskDao = taskDao,
        userActivityDao = userActivityDao,
        alarmDao = alarmDao,
        locationDao = locationDao,
        filterDao = filterDao,
        taskAttachmentDao = taskAttachmentDao,
        caldavDao = caldavDao,
        taskListMetadataDao = taskListMetadataDao,
    )

    @org.junit.Before
    fun stubDefaultEmptyLists() = kotlinx.coroutines.test.runTest {
        // Mockito suspend methods have bytecode return type Object -> unstubbed List methods return null
        whenever(caldavDao.getTasks(org.mockito.kotlin.any<Long>())).thenReturn(emptyList())
        whenever(alarmDao.getAlarms(org.mockito.kotlin.any<Long>())).thenReturn(emptyList())
        whenever(locationDao.getGeofencesForTask(org.mockito.kotlin.any<Long>())).thenReturn(emptyList())
        whenever(tagDataDao.getTagDataForTask(org.mockito.kotlin.any<Long>())).thenReturn(emptyList())
        whenever(userActivityDao.getComments(org.mockito.kotlin.any<Long>())).thenReturn(emptyList())
        whenever(taskAttachmentDao.getAttachmentsForTask(org.mockito.kotlin.any<Long>())).thenReturn(emptyList())
        whenever(taskAttachmentDao.getAttachments(org.mockito.kotlin.any<Long>())).thenReturn(emptyList())
    }

    private suspend fun stubActiveChildren(
        task: Task,
        tags: List<TagData> = listOf(
            TagData(remoteId = "tag-uuid-b", name = "Work"),
            TagData(remoteId = "tag-uuid-a", name = "home"),
        ),
        alarms: List<Alarm> = listOf(Alarm(time = 200L, type = 1), Alarm(time = 100L, type = 0)),
        listUuid: String = "list-uuid-1",
    ) {
        whenever(caldavDao.getTasks(task.id)).thenReturn(
            listOf(CaldavTask(calendar = listUuid, remoteId = "local-cd-task-random"))
        )
        whenever(alarmDao.getAlarms(task.id)).thenReturn(alarms)
        whenever(locationDao.getGeofencesForTask(task.id)).thenReturn(
            listOf(Geofence(place = "place-uid-1", isArrival = true))
        )
        whenever(tagDataDao.getTagDataForTask(task.id)).thenReturn(tags)
        whenever(userActivityDao.getComments(task.id)).thenReturn(
            listOf(UserActivity(remoteId = "comment-uuid-2", message = "hi", created = 20L))
        )
        whenever(taskAttachmentDao.getAttachmentsForTask(task.id)).thenReturn(emptyList())
    }

    @Test
    fun `active task json links tags by tagUid and is deterministic across child order`() = runTest {
        val task = Task(id = 7L, title = "Buy milk", remoteId = "task-uuid-1", creationDate = 100L, modificationDate = 500L)

        stubActiveChildren(task)
        val first = exporter.buildTaskJson(task)

        // Same logical task, same tag UUIDs, different local cross-ref order / cd_remote_id / local row ids
        whenever(caldavDao.getTasks(task.id)).thenReturn(
            listOf(CaldavTask(calendar = "list-uuid-1", remoteId = "other-device-cd-remote-id", etag = "abc"))
        )
        whenever(tagDataDao.getTagDataForTask(task.id)).thenReturn(
            listOf(
                TagData(id = 99L, remoteId = "tag-uuid-a", name = "home"),
                TagData(id = 98L, remoteId = "tag-uuid-b", name = "Work"),
            )
        )
        whenever(alarmDao.getAlarms(task.id)).thenReturn(
            listOf(Alarm(time = 100L, type = 0), Alarm(time = 200L, type = 1))
        )
        val second = exporter.buildTaskJson(task)

        assertEquals(first, second)

        val obj = Json.parseToJsonElement(first).jsonObject
        assertFalse("vtodo must not be exported (local cache path)", obj.containsKey("vtodo"))
        assertFalse("caldavTasks must not be exported (device-local link rows)", obj.containsKey("caldavTasks"))
        assertEquals("list-uuid-1", obj["listUuid"]?.jsonPrimitive?.content)

        val tagObjs = obj["tags"]!!.jsonArray.map { it.jsonObject }
        assertEquals(listOf("tag-uuid-a", "tag-uuid-b"), tagObjs.map { it["tagUid"]?.jsonPrimitive?.content })
        assertEquals(listOf("home", "Work"), tagObjs.map { it["name"]?.jsonPrimitive?.content })

        val parsed = Json { ignoreUnknownKeys = true }.decodeFromString(TaskBackup.serializer(), first)
        assertEquals("task-uuid-1", parsed.task.uuid)
        assertEquals("task-uuid-1", parsed.task.remoteId)
        assertEquals("list-uuid-1", parsed.listUuid)
        assertEquals(listOf("tag-uuid-a", "tag-uuid-b"), parsed.tags?.map { it.tagUid })
    }

    @Test
    fun `task json round trips byte identically on another device preserving task and tag uuids`() = runTest {
        val tag1 = TagData(id = 3L, remoteId = "uuid-tag-work", name = "工作", color = 0x112233, order = 2)
        val tag2 = TagData(id = 4L, remoteId = "uuid-tag-home", name = "家庭", color = 0, order = 5)
        val taskA = Task(
            id = 10L,
            title = "写周报",
            remoteId = "uuid-task-abc",
            creationDate = 1000L,
            modificationDate = 2000L,
        )
        whenever(taskDao.fetch(1L)).thenReturn(Task(id = 1L, remoteId = "uuid-parent-1", title = "父任务"))

        // Device A export
        stubActiveChildren(taskA, tags = listOf(tag1, tag2), listUuid = "list-uuid-xyz")
        whenever(taskDao.fetch(taskA.id)).thenReturn(taskA) // not parent; child parent below
        val childA = taskA.copy(parent = 1L)
        val jsonA = exporter.buildTaskJson(childA)

        // Device B: rows stored in DB with DIFFERENT local PKs and DIFFERENT local account, SAME uuids
        val taskB = taskA.copy(id = 777L, parent = 555L, remoteId = "uuid-task-abc")
        whenever(taskDao.fetch(555L)).thenReturn(Task(id = 555L, remoteId = "uuid-parent-1", title = "父任务"))
        stubActiveChildren(
            taskB,
            tags = listOf(tag1.copy(id = 100L), tag2.copy(id = 200L)),
            listUuid = "list-uuid-xyz",
        )
        val jsonB = exporter.buildTaskJson(taskB)

        assertEquals(jsonA, jsonB)
    }

    @Test
    fun `tombstone json ignores child rows and contains only task and listUuid`() = runTest {
        val tomb = Task(
            id = 9L,
            title = "Deleted",
            remoteId = "task-dead-1",
            creationDate = 100L,
            modificationDate = 900L,
            deletionDate = 890L,
        )
        stubActiveChildren(tomb, listUuid = "list-1")
        val withChildren = exporter.buildTaskJson(tomb)

        whenever(alarmDao.getAlarms(tomb.id)).thenReturn(emptyList())
        whenever(tagDataDao.getTagDataForTask(tomb.id)).thenReturn(emptyList())
        val afterCleanup = exporter.buildTaskJson(tomb)

        assertEquals(withChildren, afterCleanup)
        val keys = Json.parseToJsonElement(withChildren).jsonObject.keys
        assertTrue(keys.all { it == "task" || it == "listUuid" })
    }

    @Test
    fun `parent uuid is exported from parent task stable id`() = runTest {
        val parent = Task(id = 1L, remoteId = "parent-uuid", title = "P")
        val child = Task(id = 2L, parent = 1L, remoteId = "child-uuid", title = "C")
        whenever(taskDao.fetch(1L)).thenReturn(parent)
        stubActiveChildren(child, tags = emptyList())

        val json = exporter.buildTaskJson(child)
        val parsed = Json { ignoreUnknownKeys = true }.decodeFromString(TaskBackup.serializer(), json)
        assertEquals("parent-uuid", parsed.parentUuid)
    }

    @Test
    fun `list json strips device local fields so round trip is byte identical`() {
        val onDeviceA = CaldavCalendar(
            id = 3L,
            uuid = "list-uuid-1",
            name = "家庭",
            color = 0x123456,
            account = "account-uuid-on-device-A",
            ctag = "etag-from-server",
            url = "https://caldav.example.com/cal/1",
            lastSync = 123456789L,
        )
        val jsonA = exporter.buildListJson(onDeviceA)
        val decoded = Json { ignoreUnknownKeys = true }.decodeFromString(CaldavCalendar.serializer(), jsonA)
        val onDeviceB = decoded.copy(id = 42L, account = "account-uuid-on-device-B")
        val jsonB = exporter.buildListJson(onDeviceB)

        assertEquals(jsonA, jsonB)
        val obj = Json.parseToJsonElement(jsonA).jsonObject
        assertFalse(obj.containsKey("account"))
        assertFalse(obj.containsKey("ctag"))
        assertFalse(obj.containsKey("url"))
        assertFalse(obj.containsKey("lastSync"))
        assertEquals("家庭", obj["name"]?.jsonPrimitive?.content)
    }

    @Test
    fun `tag json preserves remoteId uuid and round trips byte identical across local row ids`() {
        val tagA = TagData(id = 5L, remoteId = "tag-uuid-1", name = "Work", color = 0xFF00, order = 3)
        val jsonA = exporter.buildTagJson(tagA)
        assertEquals("tag-uuid-1", Json.parseToJsonElement(jsonA).jsonObject["remoteId"]?.jsonPrimitive?.content)

        // Imported on device B with a different auto-generated local _id
        val decoded = Json { ignoreUnknownKeys = true }.decodeFromString(TagData.serializer(), jsonA)
        val storedOnB = decoded.copy(id = 88L)
        assertEquals(jsonA, exporter.buildTagJson(storedOnB))
        assertEquals("tag-uuid-1", exporter.tagFileKey(storedOnB.remoteId!!))
        assertNotEquals(exporter.tagFileKey("uuid-1"), exporter.tagFileKey("uuid-2"))
    }

    @Test
    fun `uuidFromPath extracts filename without extension`() {
        assertEquals("abc-123", GitTaskImporter.uuidFromPath("tasks/abc-123.json"))
        assertEquals("abc-123", GitTaskImporter.uuidFromPath("abc-123.json"))
    }
}
