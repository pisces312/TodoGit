package com.pisces312.todogit.api

import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import com.pisces312.todogit.analytics.Analytics
import com.pisces312.todogit.analytics.Firebase
import com.pisces312.todogit.data.db.Database

class TasksApiHiltProvider : TasksApiProvider() {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface ApiEntryPoint {
        val database: Database
        val queryEngine: ApiQueryEngine
        val writer: ApiWriter
        val firebase: Firebase
    }

    override val dependencies: Dependencies
        get() = EntryPointAccessors
            .fromApplication(context!!.applicationContext, ApiEntryPoint::class.java)
            .let {
                object : Dependencies {
                    override val database: Database = it.database
                    override val queryEngine: ApiQueryEngine = it.queryEngine
                    override val writer: ApiWriter = it.writer
                    override val analytics: Analytics = it.firebase
                }
            }
}
