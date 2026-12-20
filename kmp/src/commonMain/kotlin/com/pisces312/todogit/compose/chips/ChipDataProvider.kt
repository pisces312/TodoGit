package com.pisces312.todogit.compose.chips

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import co.touchlab.kermit.Logger
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import com.pisces312.todogit.broadcast.RefreshBroadcaster
import com.pisces312.todogit.compose.throttleLatest
import com.pisces312.todogit.data.dao.TagDataDao
import com.pisces312.todogit.data.entity.TagData
import com.pisces312.todogit.filters.CaldavFilter
import com.pisces312.todogit.filters.CaldavListCache
import com.pisces312.todogit.filters.appearances
import com.pisces312.todogit.filters.TagFilter

class ChipDataProvider(
    private val caldavLists: CaldavListCache,
    tagDataDao: TagDataDao,
    private val refreshBroadcaster: RefreshBroadcaster,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var tagDatas: Map<String?, TagFilter> = emptyMap()

    var listsCount: Int by mutableStateOf(0)
        private set

    var tagsVersion: Int by mutableStateOf(0)
        private set

    fun getCaldavList(caldav: String?): CaldavFilter? =
        if (caldavLists.size <= 1) null else caldavLists.getByUuid(caldav)

    fun getTag(tag: String?): TagFilter? = tagDatas[tag]

    private fun updateTags(updated: List<TagData>) {
        val tags = updated.associateBy({ it.remoteId }) { TagFilter(it) }
        // Same gate as the one in CaldavListCache: the tag tables are written on every
        // sync, and only a change to what a chip draws needs to reach the task list.
        val changed = tags.appearances() != tagDatas.appearances()
        tagDatas = tags
        if (changed) {
            Logger.d("ChipDataProvider") { "Updating tags" }
            tagsVersion++
            refreshBroadcaster.broadcastRefresh()
        }
    }

    init {
        caldavLists.updates
            .onEach {
                Logger.d("ChipDataProvider") { "Updating lists" }
                listsCount = caldavLists.size
                refreshBroadcaster.broadcastRefresh()
            }
            .launchIn(scope)
        tagDataDao
            .subscribeToTags()
            .throttleLatest(1000)
            .onEach { updateTags(it) }
            .launchIn(scope)
    }
}
