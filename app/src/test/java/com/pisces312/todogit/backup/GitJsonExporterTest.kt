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
import com.pisces312.todogit.data.dao.TagDao
import com.pisces312.todogit.data.dao.TagDataDao
import com.pisces312.todogit.data.dao.TaskAttachmentDao
import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.data.dao.TaskListMetadataDao
import com.pisces312.todogit.data.dao.UserActivityDao
import com.pisces312.todogit.data.entity.Alarm
import com.pisces312.todogit.data.entity.CaldavCalendar
import com.pisces312.todogit.data.entity.CaldavTask
import com.pisces312.todogit.data.entity.Geofence
import com.pisces312.todogit.data.entity.Tag
import com.pisces312.todogit.data.entity.TagData
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.data.entity.UserActivity

class GitJsonExporterTest {
    private val tagDataDao: TagDataDao = mock()
    private val taskDao: TaskDao = mock()
    private val userActivityDao: UserActivityDao = mock()
    private val alarmDao: AlarmDao = mock()
    private val locationDao: LocationDao = mock()
    private val tagDao: TagDao = mock()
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
        tagDao = tagDao,
        filterDao = filterDao,
        taskAttachmentDao = taskAttachmentDao,
        caldavDao = caldavDao,
        taskListMetadataDao = taskListMetadataDao,
    )

    private suspend fun stubActiveChildren(
        task: Task,
        tags: List<Tag> = listOf(Tag(name = "Work", tagUid = "local-tag-uuid-b"), Tag(name = "home", tagUid = "local-tag-uuid-a")),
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
        whenever(tagDao.getTagsForTask(task.id)).thenReturn(tags)
        whenever(userActivityDao.getComments(task.id)).thenReturn(
            listOf(UserActivity(remoteId = "comment-uuid-2", message = "hi", created = 20L))
        )
        whenever(taskAttachmentDao.getAttachmentsForTask(task.id)).thenReturn(emptyList())
    }

    @Test
    fun `active task json is deterministic regardless of tag uids child order or caldav link fields`() = runTest {
        val task = Task(id = 7L, title = "Buy milk", remoteId = "task-uuid-1", creationDate = 100L, modificationDate = 500L)

        stubActiveChildren(task)
        val first = exporter.buildTaskJson(task)

        // Simulate same logical task on another device: different tagUid, different cd_remote_id, reversed child order
        whenever(caldavDao.getTasks(task.id)).thenReturn(
            listOf(CaldavTask(calendar = "list-uuid-1", remoteId = "other-device-cd-remote-id", etag = "abc"))
        )
        whenever(tagDao.getTagsForTask(task.id)).thenReturn(
            listOf(Tag(name = "home", tagUid = "other-tag-uid-a"), Tag(name = "Work", tagUid = "other-tag-uid-b"))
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
        assertEquals(listOf("Work", "home"), obj["tags"]!!.jsonArray.map { it.jsonObject["name"]?.jsonPrimitive?.content })
        assertTrue(obj["tags"]!!.jsonArray.all { !it.jsonObject.containsKey("tagUid") })

        val parsed = Json { ignoreUnknownKeys = true }.decodeFromString(TaskBackup.serializer(), first)
        assertEquals("task-uuid-1", parsed.task.uuid)
        assertEquals("list-uuid-1", parsed.listUuid)
        assertEquals(2, parsed.tags?.size)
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
        whenever(tagDao.getTagsForTask(tomb.id)).thenReturn(emptyList())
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
    fun `tag json omits random remoteId and tagFileKey is name based and collision free`() {
        val tagA = TagData(remoteId = "random-uuid-A", name = "Work", color = 0xFF00)
        val tagB = TagData(remoteId = "random-uuid-B", name = "Work", color = 0xFF00)
        assertEquals(exporter.buildTagJson(tagA), exporter.buildTagJson(tagB))
        assertFalse(Json.parseToJsonElement(exporter.buildTagJson(tagA)).jsonObject.containsKey("remoteId"))

        assertEquals(exporter.tagFileKey("Work"), exporter.tagFileKey("  work  "))
        assertNotEquals(exporter.tagFileKey("工作"), exporter.tagFileKey("学习"))
        assertEquals(64, exporter.tagFileKey("工作").length)
    }

    @Test
    fun `uuidFromPath extracts filename without extension`() {
        assertEquals("abc-123", GitTaskImporter.uuidFromPath("tasks/abc-123.json"))
        assertEquals("abc-123", GitTaskImporter.uuidFromPath("abc-123.json"))
    }
}
