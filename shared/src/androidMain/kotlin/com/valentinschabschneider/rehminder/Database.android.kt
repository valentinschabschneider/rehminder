package com.valentinschabschneider.rehminder

import android.content.Context
import androidx.room3.Room
import com.valentinschabschneider.rehminder.data.AppDatabase
import com.valentinschabschneider.rehminder.data.DATABASE_NAME
import com.valentinschabschneider.rehminder.data.buildAppDatabase

fun createDatabase(context: Context): AppDatabase =
    Room.databaseBuilder<AppDatabase>(context, context.getDatabasePath(DATABASE_NAME).absolutePath)
        .buildAppDatabase()
