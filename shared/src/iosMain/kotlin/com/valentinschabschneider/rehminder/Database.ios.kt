package com.valentinschabschneider.rehminder

import androidx.room3.Room
import com.valentinschabschneider.rehminder.data.AppDatabase
import com.valentinschabschneider.rehminder.data.DATABASE_NAME
import com.valentinschabschneider.rehminder.data.buildAppDatabase
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask

@OptIn(ExperimentalForeignApi::class)
fun createDatabase(): AppDatabase {
    val directory = NSFileManager.defaultManager.URLForDirectory(
        directory = NSApplicationSupportDirectory,
        inDomain = NSUserDomainMask,
        appropriateForURL = null,
        create = true,
        error = null,
    )
    val path = requireNotNull(directory?.path) { "Application Support directory is unavailable" }
    return Room.databaseBuilder<AppDatabase>("$path/$DATABASE_NAME").buildAppDatabase()
}
