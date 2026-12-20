package com.pisces312.todogit.activities

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import com.pisces312.todogit.R
import com.pisces312.todogit.activities.TagSettingsActivity.Companion.EXTRA_TAG_DATA
import com.pisces312.todogit.analytics.Reporting
import com.pisces312.todogit.billing.PurchaseState
import com.pisces312.todogit.broadcast.RefreshBroadcaster
import com.pisces312.todogit.caldav.metadata.TagMetadataEditor
import com.pisces312.todogit.data.dao.TagDataDao
import com.pisces312.todogit.data.entity.TagData
import com.pisces312.todogit.sync.SyncAdapters
import com.pisces312.todogit.viewmodel.TagSettingsViewModel
import javax.inject.Inject

@HiltViewModel
class TagSettingsHiltViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    tagDataDao: TagDataDao,
    refreshBroadcaster: RefreshBroadcaster,
    reporting: Reporting,
    purchaseState: PurchaseState,
    tagMetadataSync: TagMetadataEditor,
    syncAdapters: SyncAdapters,
    @ApplicationContext context: Context,
) : TagSettingsViewModel(
    tagDataDao = tagDataDao,
    refreshBroadcaster = refreshBroadcaster,
    reporting = reporting,
    purchaseState = purchaseState,
    tagMetadataSync = tagMetadataSync,
    syncAdapters = syncAdapters,
    isDark = context.resources.getBoolean(R.bool.is_dark),
    hasColorWheel = true,
    tagData = savedStateHandle.get<TagData>(EXTRA_TAG_DATA) ?: TagData(),
)
