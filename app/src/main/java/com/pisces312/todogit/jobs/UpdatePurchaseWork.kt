package com.pisces312.todogit.jobs

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import com.pisces312.todogit.analytics.Firebase
import com.pisces312.todogit.billing.Inventory
import com.pisces312.todogit.billing.PlayBilling
import com.pisces312.todogit.billing.PlayBillingUnrecoverableException
import com.pisces312.todogit.injection.BaseWorker
import timber.log.Timber

@HiltWorker
class UpdatePurchaseWork @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted workerParams: WorkerParameters,
    firebase: Firebase,
    private val inventory: Inventory,
    private val billing: PlayBilling,
) : BaseWorker(context, workerParams, firebase) {
    override suspend fun run(): Result {
        try {
            billing.queryPurchases()
        } catch (e: PlayBillingUnrecoverableException) {
            Timber.w(e)
            return Result.failure()
        } catch (e: Exception) {
            Timber.e(e)
            return Result.retry()
        }
        return with(inventory.purchases.values) {
            when {
                any { it.needsAcknowledgement } -> Result.retry()
                all { it.isPurchased } -> Result.success()
                else -> Result.retry()
            }
        }
    }
}