package com.pisces312.todogit.filters

import com.pisces312.todogit.CommonParcelize

@CommonParcelize
data class EmptyFilter(
    override val sql: String? = "WHERE 0",
    override val title: String = ""
) : Filter() {
    override fun areItemsTheSame(other: FilterListItem): Boolean = false
}