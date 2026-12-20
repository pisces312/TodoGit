package com.pisces312.todogit.data

import com.todoroo.astrid.api.PermaSql
import com.pisces312.todogit.data.dao.TaskDao
import com.pisces312.todogit.data.db.SuspendDbUtils.eachChunk
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.data.sql.Field
import com.pisces312.todogit.data.sql.Query
import com.pisces312.todogit.filters.Filter
import com.pisces312.todogit.preferences.QueryPreferences

suspend fun TaskDao.fetchTasks(preferences: QueryPreferences, filter: Filter): List<TaskContainer> =
    fetchTasks(TaskListQuery.getQuery(preferences, filter))

suspend fun TaskDao.setCollapsed(preferences: QueryPreferences, filter: Filter, collapsed: Boolean) {
    fetchTasks(preferences, filter)
        .filter { if (collapsed) it.hasChildren() && !it.isCollapsed else it.isCollapsed }
        .map(TaskContainer::id)
        .eachChunk { setCollapsed(it, collapsed) }
}

suspend fun TaskDao.fetchFiltered(filter: Filter): List<Task> = fetchFiltered(filter.sql!!)

suspend fun TaskDao.fetchFiltered(queryTemplate: String): List<Task> {
    val query = getQuery(queryTemplate, Task.FIELDS)
    val tasks = fetchTasks(query)
    return tasks.map(TaskContainer::task)
}

suspend fun TaskDao.count(filter: Filter): Int = countSql(filter.sql!!)

suspend fun TaskDao.countSql(sql: String): Int = count(getQuery(sql, Field.COUNT))

suspend fun TaskDao.countCompletedSql(sql: String): Int {
    val completedSql = sql.replace("tasks.completed<=0", "tasks.completed>0")
    return if (completedSql != sql) {
        count(getQuery(completedSql, Field.COUNT))
    } else {
        0
    }
}

private fun getQuery(queryTemplate: String, vararg fields: Field): String =
    Query.select(*fields)
        .withQueryTemplate(PermaSql.replacePlaceholdersForQuery(queryTemplate))
        .from(Task.TABLE)
        .toString()
