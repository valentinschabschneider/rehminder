package com.valentinschabschneider.rehminder.data

import android.content.ContextWrapper
import androidx.room3.Room
import androidx.room3.RoomDatabase
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.Dispatchers

/** Runs [test] with the app's real database in [file], or in memory. */
internal inline fun <T> withDatabase(file: File? = null, test: (AppDatabase) -> T): T {
    val context = ContextWrapper(null)
    val builder = if (file == null) {
        Room.inMemoryDatabaseBuilder<AppDatabase>(context)
    } else {
        Room.databaseBuilder<AppDatabase>(context, file.absolutePath)
    }
    // Chosen here, because Room would ask the phone how much memory it has.
    val database = builder.setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
        .setQueryCoroutineContext(Dispatchers.Default)
        .buildAppDatabase()
    return try {
        test(database)
    } finally {
        database.close()
    }
}

internal inline fun <T> withTempFolder(test: (File) -> T): T {
    val folder = createTempDirectory("rehminder").toFile()
    return try {
        test(folder)
    } finally {
        folder.deleteRecursively()
    }
}
