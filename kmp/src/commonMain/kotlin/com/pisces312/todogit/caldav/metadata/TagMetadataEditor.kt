package com.pisces312.todogit.caldav.metadata

import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.dao.TagDataDao
import com.pisces312.todogit.data.entity.CaldavAccount
import com.pisces312.todogit.data.entity.TagData
import com.pisces312.todogit.data.NO_ORDER
import com.pisces312.todogit.filters.TagFilter
import com.pisces312.todogit.preferences.FilterPreferences.Companion.delete
import com.pisces312.todogit.filters.key
import com.pisces312.todogit.preferences.TasksPreferences

open class TagMetadataEditor(
    private val caldavDao: CaldavDao,
    private val tagDataDao: TagDataDao,
    protected val preferences: TasksPreferences,
) {
    suspend fun primaryAccount(): CaldavAccount? = caldavDao.getMetadataPrimary(preferredPrimaryId())

    suspend fun isPrimary(account: CaldavAccount): Boolean = primaryAccount()?.id == account.id

    data class ToggleState(
        val visible: Boolean = false,
        val checked: Boolean = false,
        val interactable: Boolean = true,
        val forcedByTasksOrg: Boolean = false,
        val otherPrimary: String? = null,
    )

    suspend fun toggleState(account: CaldavAccount): ToggleState {
        if (!account.isCaldavAccount) return ToggleState()
        val primary = primaryAccount()
        val forced = primary?.accountType == CaldavAccount.TYPE_TASKS
        return ToggleState(
            visible = true,
            checked = primary?.id == account.id,
            interactable = !forced,
            forcedByTasksOrg = forced,
            otherPrimary = primary
                ?.takeIf { it.id != account.id }
                ?.let { it.name ?: it.username ?: "" },
        )
    }

    suspend fun newAccountToggleState(): ToggleState {
        val primary = primaryAccount()
        val forced = primary?.accountType == CaldavAccount.TYPE_TASKS
        return ToggleState(
            visible = true,
            checked = false,
            interactable = !forced,
            forcedByTasksOrg = forced,
            otherPrimary = primary?.let { it.name ?: it.username ?: "" },
        )
    }

    suspend fun deleteTag(tag: TagData) {
        if (primaryAccount() != null) tagDataDao.deleteWithTombstone(tag) else tagDataDao.delete(tag)
        finalizeDeletedTags(listOf(tag))
    }

    suspend fun renameTag(
        remoteId: String,
        name: String,
        color: Int,
        icon: String?,
        colorChanged: Boolean,
        iconChanged: Boolean,
        order: Int = NO_ORDER,
    ): TagData? = tagDataDao.renameTag(
        remoteId, name, color, icon, colorChanged, iconChanged, order,
        queueTombstone = primaryAccount() != null,
    )

    suspend fun finalizeDeletedTags(tags: List<TagData>) {
        preferences.delete(tags.map { TagFilter(it).key() })
    }

    protected suspend fun preferredPrimaryId(): Long =
        preferences.get(TasksPreferences.metadataPrimaryAccount, 0L)

    open suspend fun markOrderDirty() = Unit

    open suspend fun diagnostics(): String = ""
}
