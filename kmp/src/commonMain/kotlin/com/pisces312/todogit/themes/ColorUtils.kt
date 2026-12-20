package com.pisces312.todogit.themes

import androidx.compose.ui.graphics.Color

fun contentColorFor(backgroundColor: Int): Color =
    Color(contentColor(backgroundColor))
