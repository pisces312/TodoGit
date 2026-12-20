package com.pisces312.todogit.compose

import androidx.activity.compose.BackHandler
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pisces312.todogit.R
import com.pisces312.todogit.billing.PurchaseActivityViewModel
import com.pisces312.todogit.compose.PurchaseText.SubscriptionScreen
import com.pisces312.todogit.extensions.Context.findActivity

@Composable
fun PurchaseScreen(
    onBack: () -> Unit,
    onPurchased: () -> Unit = onBack,
    onSignIn: () -> Unit = {},
    existingSubscriber: Boolean = false,
    hasTasksAccount: Boolean = false,
) {
    BackHandler { onBack() }
    val viewModel: PurchaseActivityViewModel = hiltViewModel()
    val state = viewModel.viewState.collectAsStateWithLifecycle().value
    LaunchedEffect(state.purchased) {
        if (state.purchased) {
            onPurchased()
        }
    }
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    SubscriptionScreen(
        nameYourPrice = state.nameYourPrice,
        sliderPosition = state.price.takeIf { it > 0 } ?: 10f,
        feature = state.feature,
        github = state.isGithub,
        showMoreOptions = state.showMoreOptions,
        existingSubscriber = existingSubscriber,
        hasTasksAccount = hasTasksAccount,
        onSignIn = onSignIn,
        subscribe = { price, isMonthly ->
            context.findActivity()?.let { viewModel.purchase(it, price, isMonthly) }
        },
        setPrice = { viewModel.setPrice(it) },
        setNameYourPrice = { viewModel.setNameYourPrice(it) },
        onBack = onBack,
        skus = state.skus,
        snackbarHostState = snackbarHostState,
    )
    val dismissLabel = stringResource(R.string.dismiss)
    LaunchedEffect(state.error) {
        if (state.error?.isNotBlank() == true) {
            snackbarHostState.showSnackbar(
                message = state.error,
                actionLabel = dismissLabel,
                duration = SnackbarDuration.Long,
            )
            viewModel.dismissError()
        }
    }
}
