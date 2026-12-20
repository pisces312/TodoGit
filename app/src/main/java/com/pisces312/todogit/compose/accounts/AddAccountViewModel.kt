package com.pisces312.todogit.compose.accounts

import dagger.hilt.android.lifecycle.HiltViewModel
import com.pisces312.todogit.billing.PurchaseState
import com.pisces312.todogit.data.dao.CaldavDao
import javax.inject.Inject

@HiltViewModel
class AddAccountViewModel @Inject constructor(
    caldavDao: CaldavDao,
    purchaseState: PurchaseState,
) : com.pisces312.todogit.viewmodel.AddAccountViewModel(caldavDao, purchaseState)
