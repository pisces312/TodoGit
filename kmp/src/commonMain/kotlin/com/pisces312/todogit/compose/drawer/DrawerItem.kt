package com.pisces312.todogit.compose.drawer

import com.pisces312.todogit.data.OpenTaskApp
import com.pisces312.todogit.filters.NavigationDrawerSubheader
import com.pisces312.todogit.filters.key

sealed class DrawerItem {
    data class Filter(
        val title: String,
        val icon: String?,
        val color: Int = 0,
        val adjustColor: Boolean = false,
        val count: Int = 0,
        val shareCount: Int = 0,
        val selected: Boolean = false,
        val filter: com.pisces312.todogit.filters.Filter,
    ) : DrawerItem() {
        override fun key() = filter.key()
    }

    data class Header(
        val title: String,
        val collapsed: Boolean,
        val hasError: Boolean = false,
        val canAdd: Boolean = false,
        val hasChildren: Boolean = true,
        val openTaskApp: OpenTaskApp? = null,
        val header: NavigationDrawerSubheader,
    ) : DrawerItem() {
        override fun key() = "header_${header.subheaderType}_${header.id}"
    }

    data object SignIn : DrawerItem() {
        override fun key() = "sign_in"
    }

    abstract fun key(): String
}
