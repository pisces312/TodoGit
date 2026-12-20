package com.pisces312.todogit

object Strings {
    @JvmStatic
    fun isNullOrEmpty(string: String?) = string?.isEmpty() ?: true
}