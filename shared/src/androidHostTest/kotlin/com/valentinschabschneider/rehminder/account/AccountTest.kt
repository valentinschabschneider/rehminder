package com.valentinschabschneider.rehminder.account

import com.valentinschabschneider.rehminder.data.ReminderEntity
import com.valentinschabschneider.rehminder.data.ReminderRepository
import com.valentinschabschneider.rehminder.data.SyncDao
import com.valentinschabschneider.rehminder.data.SyncStateEntity
import com.valentinschabschneider.rehminder.data.withDatabase
import com.valentinschabschneider.rehminder.domain.Alert
import com.valentinschabschneider.rehminder.domain.FakePhone
import com.valentinschabschneider.rehminder.domain.ReminderEngine
import com.valentinschabschneider.rehminder.sync.SupabaseRemote
import com.valentinschabschneider.rehminder.sync.Syncer
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.MemoryCodeVerifierCache
import io.github.jan.supabase.auth.MemorySessionManager
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.user.UserInfo
import io.github.jan.supabase.auth.user.UserSession
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest

/** The account with the real database and Supabase client. Only the server's answers are made up. */
class AccountTest {
    private val t0 = Instant.parse("2026-12-17T20:00:00Z")
    private val reminder = ReminderEntity(
        id = "swim", title = "Pack swim bag", notes = "", notBefore = null, placeId = null, placeTrigger = null,
        deadline = null, deadlineAction = "ring", completedAt = null, createdAt = t0, updatedAt = t0,
    )

    /** What the server answers to uploads and to deleting the account. */
    private var answer = HttpStatusCode.Created
    /** The rows of each table. Without any entry, the server is broken. */
    private val downloads = mutableMapOf("places" to "[]", "reminders" to "[]")
    private val posts = mutableListOf<String>()

    private val server = MockEngine { request ->
        val json = headersOf(HttpHeaders.ContentType, "application/json")
        if (request.method == HttpMethod.Get) {
            val rows = downloads[request.url.encodedPath.substringAfterLast('/')] ?: return@MockEngine respond("", HttpStatusCode.BadGateway)
            return@MockEngine respond(rows, HttpStatusCode.OK, json)
        }
        posts += request.url.encodedPath
        val body = if (answer.value < 400) "" else """{"message":"No","code":"23514","details":null,"hint":null}"""
        respond(body, answer, json)
    }

    private fun test(block: suspend Phone.() -> Unit) = runTest {
        withDatabase { database ->
            val supabase = createSupabaseClient("https://example.supabase.co", "key") {
                httpEngine = server
                install(Auth) {
                    sessionManager = MemorySessionManager()
                    codeVerifierCache = MemoryCodeVerifierCache()
                    enableLifecycleCallbacks = false
                    alwaysAutoRefresh = false
                }
                install(Postgrest)
            }
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            try {
                supabase.auth.awaitInitialization()
                supabase.auth.importSession(
                    UserSession("token", "refresh", expiresIn = 3600, tokenType = "bearer", user = UserInfo(aud = "", id = "user")),
                    autoRefresh = false,
                )
                val phone = FakePhone()
                val dao = database.syncDao()
                val engine = ReminderEngine(ReminderRepository(database.reminderDao()), phone)
                Phone(dao, supabase, Account(supabase, Syncer(dao, SupabaseRemote(supabase)), dao, engine, phone, scope), phone).block()
            } finally {
                scope.cancel()
                supabase.close()
            }
        }
    }

    private class Phone(val dao: SyncDao, val supabase: SupabaseClient, val account: Account, val alerts: FakePhone)

    @Test
    fun signingOutAsksFirstWhenTheServerRefusedSomething() {
        for (status in listOf(400, 403, 409, 422)) test {
            answer = HttpStatusCode.fromValue(status)
            dao.saveReminder(reminder)

            assertTrue(account.sync(), "$status only concerns the row")
            assertFalse(account.signOut())
            assertEquals(reminder, dao.findReminder("swim"))
            assertNotNull(supabase.auth.currentUserOrNull())

            assertTrue(account.signOut(discardUnsynced = true))
            assertEquals(emptyList(), dao.allReminderIds())
            assertNull(supabase.auth.currentUserOrNull())
        }
    }

    @Test
    fun otherErrorsFailTheWholeSync() {
        for (status in listOf(401, 408, 429, 500, 503)) test {
            answer = HttpStatusCode.fromValue(status)
            dao.saveReminder(reminder)

            assertFalse(account.sync(), "$status")
            assertTrue(account.syncStatus.value is SyncStatus.Failed)
            assertTrue(dao.hasChangesToUpload())
        }
    }

    @Test
    fun whatWasStoredBeforeAFailureStillAlerts() = test {
        dao.saveReminder(reminder.copy(notBefore = t0, needsSync = false))
        downloads["places"] = """
            [{"id":"home","name":"Home","latitude":48.1,"longitude":14.9,"radius_m":150,"google_place_id":null,
            "address":null,"is_saved":true,"location_fetched_at":null,"created_at":"$t0","updated_at":"$t0",
            "deleted_at":null,"synced_at":"$t0"}]
        """
        downloads -= "reminders"

        assertFalse(account.sync())

        assertEquals(listOf(Alert.Start), alerts.shown)
    }

    @Test
    fun signingOutAfterASyncRemovesEverything() = test {
        dao.saveReminder(reminder)
        assertTrue(account.signOut())
        assertEquals(emptyList(), dao.allReminderIds())
        assertNull(dao.state("user"))
    }

    @Test
    fun deletingTheAccountKeepsTheRemindersOnThisPhone() = test {
        answer = HttpStatusCode.NoContent
        dao.saveState(SyncStateEntity("user"))
        dao.saveReminder(reminder.copy(needsSync = false))

        assertTrue(account.deleteAccount())

        assertEquals(listOf("/rest/v1/rpc/delete_account"), posts)
        assertNull(supabase.auth.currentUserOrNull())
        assertEquals(reminder, dao.findReminder("swim"))
        assertNull(dao.state("user"))
    }

    @Test
    fun aFailedDeletionChangesNothing() = test {
        answer = HttpStatusCode.InternalServerError
        dao.saveState(SyncStateEntity("user"))
        dao.saveReminder(reminder.copy(needsSync = false))

        assertFalse(account.deleteAccount())

        assertNotNull(supabase.auth.currentUserOrNull())
        assertEquals(reminder.copy(needsSync = false), dao.findReminder("swim"))
        assertNotNull(dao.state("user"))
    }
}
