package com.pisces312.todogit.injection

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.pisces312.todogit.themes.Theme
import com.pisces312.todogit.themes.ThemeColor
import javax.inject.Inject

abstract class ThemedInjectingAppCompatActivity protected constructor() : AppCompatActivity() {
    @Inject lateinit var tasksTheme: Theme
    @Inject lateinit var themeColor: ThemeColor

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tasksTheme.applyThemeAndStatusBarColor(this)
        title = null
    }
}