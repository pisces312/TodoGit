package com.pisces312.todogit.compose

import androidx.navigation.NavController

fun NavController.navigateClearingBackStack(route: Any) =
    navigate(route) { popUpTo(0) { inclusive = true } }
