package com.pisces312.todogit

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import org.junit.After
import com.pisces312.todogit.data.db.Database

abstract class DatabaseTest {
    protected val db: Database = Room.inMemoryDatabaseBuilder<Database>()
        .setDriver(BundledSQLiteDriver())
        .addCallback(Database.CALLBACK)
        .build()

    @After
    fun closeDb() {
        db.close()
    }
}
