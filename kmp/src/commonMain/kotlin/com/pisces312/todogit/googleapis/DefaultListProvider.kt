package com.pisces312.todogit.googleapis

import com.pisces312.todogit.filters.CaldavFilter

interface DefaultListProvider {
    suspend fun getDefaultList(): CaldavFilter
    suspend fun clearDefaultList()
}
