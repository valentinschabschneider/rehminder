package com.valentinschabschneider.rehminder.data

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Opens databases as older app versions created them. Room migrates them and then checks every table itself. */
class MigrationTest {
    @Test
    fun remindersSurviveTheUpdateFromEveryVersion() = runTest {
        for (version in 1..8) withTempFolder { folder ->
            val file = File(folder, "test.db")
            createOldDatabase(file, version)

            withDatabase(file) { database ->
                val reminder = database.reminderDao().observeReminders().first().single()
                assertEquals("Pack swim bag", reminder.title, "From version $version")
                assertEquals("home", reminder.placeId)
                assertEquals(Instant.fromEpochMilliseconds(CREATED), reminder.createdAt)
                assertEquals("gently", reminder.nag)
                assertEquals(null, reminder.timeZone)
                assertEquals(true, database.reminderDao().observePlaces().first().single().isSaved)
            }
        }
    }

    private fun createOldDatabase(file: File, version: Int) {
        val schema = Json.parseToJsonElement(File(SCHEMAS, "$version.json").readText()).jsonObject.getValue("database").jsonObject
        val connection = BundledSQLiteDriver().open(file.absolutePath)
        try {
            for (entity in schema.getValue("entities").jsonArray.map { it.jsonObject }) {
                connection.create(entity, entity)
                entity["indices"]?.jsonArray?.forEach { connection.create(it.jsonObject, entity) }
            }
            schema.getValue("setupQueries").jsonArray.forEach { connection.execSQL(it.jsonPrimitive.content) }
            connection.execSQL("PRAGMA user_version = $version")
            connection.execSQL(
                """
                INSERT INTO places (id, name, latitude, longitude, radius_m, created_at, updated_at, needs_sync)
                VALUES ('home', 'Home', 48.1, 14.9, 150, $CREATED, $CREATED, 1)
                """,
            )
            connection.execSQL(
                """
                INSERT INTO reminders
                    (id, title, notes, place_id, place_trigger, deadline_action, created_at, updated_at, needs_sync)
                VALUES ('swim', 'Pack swim bag', '', 'home', 'arrive', 'ring', $CREATED, $CREATED, 1)
                """,
            )
        } finally {
            connection.close()
        }
    }

    private fun SQLiteConnection.create(part: JsonObject, entity: JsonObject) = execSQL(
        part.getValue("createSql").jsonPrimitive.content
            .replace("\${TABLE_NAME}", entity.getValue("tableName").jsonPrimitive.content),
    )

    private companion object {
        val SCHEMAS = File("schemas/com.valentinschabschneider.rehminder.data.AppDatabase")
        const val CREATED = 1_797_000_000_000
    }
}
