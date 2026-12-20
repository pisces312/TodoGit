package com.pisces312.todogit.data

import co.touchlab.kermit.Logger
import kotlin.jvm.JvmStatic
import com.pisces312.todogit.data.TaskListQueryNonRecursive.getNonRecursiveQuery
import com.pisces312.todogit.data.TaskListQueryRecursive.getRecursiveQuery
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.data.entity.CaldavCalendar
import com.pisces312.todogit.data.entity.CaldavTask
import com.pisces312.todogit.data.entity.Geofence
import com.pisces312.todogit.data.entity.Place
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.data.sql.Criterion
import com.pisces312.todogit.data.sql.Field.Companion.field
import com.pisces312.todogit.data.sql.Join
import com.pisces312.todogit.filters.AstridOrderingFilter
import com.pisces312.todogit.filters.Filter
import com.pisces312.todogit.preferences.QueryPreferences
import com.pisces312.todogit.time.DateTimeUtils2.currentTimeMillis

object TaskListQuery {
    private const val CALDAV_METADATA_JOIN = "for_caldav"
    private val JOIN_CALDAV = Criterion.and(
            Task.ID.eq(field("$CALDAV_METADATA_JOIN.cd_task")),
            field("$CALDAV_METADATA_JOIN.cd_deleted").eq(0))
    val JOINS = """
        ${Join.left(CaldavTask.TABLE.`as`(CALDAV_METADATA_JOIN), JOIN_CALDAV)}
        ${Join.left(CaldavCalendar.TABLE, field("$CALDAV_METADATA_JOIN.cd_calendar").eq(CaldavCalendar.UUID))}
        ${Join.left(CaldavAccount.TABLE, CaldavCalendar.ACCOUNT.eq(CaldavAccount.UUID))}
        ${Join.left(Geofence.TABLE, Geofence.TASK.eq(Task.ID))}
        ${Join.left(Place.TABLE, Place.UID.eq(Geofence.PLACE))}
    """.trimIndent()
    val FIELDS = listOf(
            field("tasks.*"),
            field("$CALDAV_METADATA_JOIN.*"),
            field("${CaldavAccount.ACCOUNT_TYPE}").`as`("accountType"),
            field("geofences.*"),
            field("places.*"))

    @JvmStatic
    fun getQuery(
        preferences: QueryPreferences,
        filter: Filter,
        limit: Int? = null,
        showCollapsed: Boolean = false,
    ): String {
        val start = currentTimeMillis()
        return when {
            filter.supportsManualSort() && preferences.isManualSort ->
                getRecursiveQuery(filter, preferences, limit, showCollapsed)

            filter is AstridOrderingFilter && preferences.isAstridSort ->
                getNonRecursiveQuery(filter, preferences, limit)

            filter.supportsSorting() ->
                getRecursiveQuery(filter, preferences, limit, showCollapsed)

            else -> getNonRecursiveQuery(filter, preferences, limit)
        }.also { Logger.v("TaskListQuery") { "Building query took ${currentTimeMillis() - start}ms" } }
    }
}
