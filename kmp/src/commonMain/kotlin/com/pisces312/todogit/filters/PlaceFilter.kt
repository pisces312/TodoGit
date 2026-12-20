package com.pisces312.todogit.filters

import com.pisces312.todogit.CommonParcelize
import com.pisces312.todogit.data.NO_COUNT
import com.pisces312.todogit.data.dao.TaskDao.TaskCriteria.activeAndVisible
import com.pisces312.todogit.data.entity.Geofence
import com.pisces312.todogit.data.entity.Place
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.data.sql.Criterion.Companion.and
import com.pisces312.todogit.data.sql.Field.Companion.field
import com.pisces312.todogit.data.sql.Join.Companion.inner
import com.pisces312.todogit.data.sql.QueryTemplate
import com.pisces312.todogit.themes.TasksIcons

@CommonParcelize
data class PlaceFilter(
    val place: Place,
    override val count: Int = NO_COUNT,
) : Filter() {
    override val valuesForNewTasks: String
        get() = mapToSerializedString(mapOf(Place.KEY to place.uid!!))
    override val sql: String
        get() = QueryTemplate()
            .join(inner(G2, Task.ID.eq(G2_TASK)))
            .join(inner(P2, P2_UID.eq(G2_PLACE)))
            .where(and(activeAndVisible(), G2_PLACE.eq(place.uid)))
            .toString()

    override val order: Int
        get() = place.order

    override val icon: String
        get() = place.icon?.takeIf { it.isNotBlank() } ?: TasksIcons.PLACE

    override val title: String
        get() = place.displayName

    override val tint: Int
        get() = place.color

    val uid: String
        get() = place.uid!!

    override fun areItemsTheSame(other: FilterListItem): Boolean {
        return other is PlaceFilter && place.id == other.place.id
    }

    companion object {
        private val G2 = Geofence.TABLE.`as`("G2")
        private val G2_PLACE = field("G2.place")
        private val G2_TASK = field("G2.task")
        private val P2 = Place.TABLE.`as`("P2")
        private val P2_UID = field("P2.uid")
    }
}
