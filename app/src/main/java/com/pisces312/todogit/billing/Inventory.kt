package com.pisces312.todogit.billing

import android.content.Context
import androidx.lifecycle.MutableLiveData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.pisces312.todogit.BuildConfig
import com.pisces312.todogit.LocalBroadcastManager
import com.pisces312.todogit.R
import com.pisces312.todogit.TasksApplication.Companion.IS_GENERIC
import com.pisces312.todogit.data.dao.CaldavDao
import com.pisces312.todogit.data.entity.CaldavAccount.Companion.TYPE_CALDAV
import com.pisces312.todogit.data.entity.CaldavAccount.Companion.TYPE_TASKS
import com.pisces312.todogit.data.isTasksSubscription
import com.pisces312.todogit.extensions.Context.openUri
import com.pisces312.todogit.injection.ApplicationScope
import com.pisces312.todogit.preferences.Preferences
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class Inventory @Inject constructor(
    @ApplicationScope scope: CoroutineScope,
    private val preferences: Preferences,
    private val playPurchases: PlayPurchases,
    private val localBroadcastManager: LocalBroadcastManager,
    private val caldavDao: CaldavDao,
) : PurchaseState {
    val subscription = MutableLiveData<PlayPurchase?>()

    val currentSubscription: PlayPurchase?
        get() = playPurchases.state.value.subscription

    val purchases: Map<String, PlayPurchase>
        get() = playPurchases.state.value.purchases

    override var hasTasksAccount = false
        private set

    override val hasTasksSubscription: Boolean
        get() = currentSubscription?.isTasksSubscription == true || hasTasksAccount

    val begForMoney: Boolean
        get() = if (IS_GENERIC) !hasTasksAccount else !hasPro

    override fun purchasedThemes() = hasPro || playPurchases.purchasedThemes

    @Suppress("KotlinConstantConditions")
    override val hasPro: Boolean
        get() = IS_GENERIC ||
                (BuildConfig.DEBUG && preferences.getBoolean(R.string.p_debug_pro, false)) ||
                hasTasksAccount ||
                playPurchases.hasPro

    suspend fun updateTasksAccount() {
        hasTasksAccount = caldavDao.getAccounts(TYPE_TASKS, TYPE_CALDAV).any {
            it.isTasksSubscription()
        }
    }

    fun getPurchase(sku: String) = playPurchases.get(sku)

    fun unsubscribe(context: Context): Boolean {
        currentSubscription?.let {
            context.openUri(R.string.manage_subscription_url, it.sku)
        }
        return false
    }

    init {
        scope.launch {
            playPurchases.load()
        }
        scope.launch(Dispatchers.Main.immediate) {
            playPurchases.updates.collect {
                subscription.value = playPurchases.state.value.subscription
                localBroadcastManager.broadcastPurchasesUpdated()
            }
        }
    }
}
