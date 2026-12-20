package com.pisces312.todogit.filters

import com.pisces312.todogit.CommonParcelize
import com.pisces312.todogit.data.NO_COUNT
import com.pisces312.todogit.data.dao.TaskDao.TaskCriteria.activeAndVisible
import com.pisces312.todogit.data.entity.Tag
import com.pisces312.todogit.data.entity.TagData
import com.pisces312.todogit.data.entity.Task
import com.pisces312.todogit.data.sql.Criterion.Companion.and
import com.pisces312.todogit.data.sql.Join.Companion.inner
import com.pisces312.todogit.data.sql.QueryTemplate

@CommonParcelize
data class TagFilter(
    val tagData: TagData,
    override val count: Int = NO_COUNT,
    override var filterOverride: String? = null,
) : AstridOrderingFilter() {
    override val title: String
        get() = tagData.name ?: ""
    override val sql: String
        get() = QueryTemplate()
            .join(inner(Tag.TABLE, Task.ID.eq(Tag.TASK)))
            .where(and(Tag.TAG_UID.eq(uuid), activeAndVisible()))
            .toString()

    override val order: Int
        get() = tagData.order

    override val valuesForNewTasks: String
        get() = mapToSerializedString(mapOf(Tag.KEY to tagData.name!!))

    override val icon: String?
        get() = tagData.icon

    override val tint: Int
        get() = tagData.color ?: 0

    val uuid: String
        get() = tagData.remoteId!!

    override fun areItemsTheSame(other: FilterListItem): Boolean {
        return other is TagFilter && tagData.id!! == other.tagData.id
    }
}
