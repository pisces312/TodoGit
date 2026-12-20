package com.pisces312.todogit.billing

interface StoreSubscriptionProvider : SubscriptionProvider {
    override val current: SubscriptionProvider.SubscriptionInfo?
}
