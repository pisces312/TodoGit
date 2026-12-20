package com.pisces312.todogit.filters

import com.pisces312.todogit.CommonParcelize
import com.pisces312.todogit.data.entity.CaldavCalendar
import com.pisces312.todogit.data.entity.CaldavTask
import com.pisces312.todogit.data.entity.Geofence
import com.pisces312.todogit.data.entity.Place
import com.pisces312.todogit.data.entity.Tag
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.data.entity.UserActivity
import com.pisces312.todogit.data.sql.Criterion
import com.pisces312.todogit.data.sql.Join
import com.pisces312.todogit.data.sql.Query
import com.pisces312.todogit.data.sql.QueryTemplate

@CommonParcelize
data class SearchFilter(
    override val title: String,
    val query: String,
) : Filter() {
    override val sql: String
        get() {
            val matcher = "%$query%"
            return QueryTemplate()
                .where(
                    Criterion.and(
                        Task.DELETION_DATE.eq(0),
                        Criterion.or(
                            Task.NOTES.like(matcher),
                            Task.TITLE.like(matcher),
                            Task.ID.`in`(
                                Query.select(Tag.TASK)
                                    .from(Tag.TABLE)
                                    .where(Tag.NAME.like(matcher))
                            ),
                            Task.UUID.`in`(
                                Query.select(UserActivity.TASK)
                                    .from(UserActivity.TABLE)
                                    .where(UserActivity.MESSAGE.like(matcher))
                            ),
                            Task.ID.`in`(
                                Query.select(Geofence.TASK)
                                    .from(Geofence.TABLE)
                                    .join(Join.inner(Place.TABLE, Place.UID.eq(Geofence.PLACE)))
                                    .where(
                                        Criterion.or(
                                            Place.NAME.like(matcher),
                                            Place.ADDRESS.like(matcher)
                                        )
                                    )
                            ),
                            Task.ID.`in`(
                                Query.select(CaldavTask.TASK)
                                    .from(CaldavTask.TABLE)
                                    .join(
                                        Join.inner(
                                            CaldavCalendar.TABLE,
                                            CaldavCalendar.UUID.eq(CaldavTask.CALENDAR)
                                        )
                                    )
                                    .where(CaldavCalendar.NAME.like(matcher))
                            ),
                        )
                    )
                )
                .toString()
        }

    override fun areItemsTheSame(other: FilterListItem): Boolean {
        return other is SearchFilter
    }

    override fun supportsHiddenTasks() = false
}