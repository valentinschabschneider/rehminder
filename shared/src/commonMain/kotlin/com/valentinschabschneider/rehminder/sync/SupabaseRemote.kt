package com.valentinschabschneider.rehminder.sync

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Order

/** The places and reminders tables through PostgREST. Row level security limits them to the signed-in user. */
class SupabaseRemote(private val supabase: SupabaseClient) : SyncRemote {
    override suspend fun uploadPlaces(places: List<RemotePlace>) = refusable {
        supabase.from(PLACES).upsert(places) { onConflict = "id" }
    }

    override suspend fun uploadReminders(reminders: List<RemoteReminder>) = refusable {
        supabase.from(REMINDERS).upsert(reminders) { onConflict = "id" }
    }

    override suspend fun placesChangedAfter(after: String?, limit: Int): List<RemotePlace> =
        supabase.from(PLACES).select {
            if (after != null) filter { gt("synced_at", after) }
            order("synced_at", Order.ASCENDING)
            limit(limit.toLong())
        }.decodeList()

    override suspend fun remindersChangedAfter(after: String?, limit: Int): List<RemoteReminder> =
        supabase.from(REMINDERS).select {
            if (after != null) filter { gt("synced_at", after) }
            order("synced_at", Order.ASCENDING)
            limit(limit.toLong())
        }.decodeList()

    /**
     * Only what is wrong with the rows themselves, such as one that breaks a rule of the table. A missing sign-in, too
     * many requests or a broken server concern the whole sync.
     */
    private suspend fun refusable(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: RestException) {
            if (e.statusCode in REFUSED) throw RejectedByServer(e) else throw e
        }
    }

    private companion object {
        const val PLACES = "places"
        const val REMINDERS = "reminders"

        /** Bad Request, Forbidden, Conflict and Unprocessable Content. */
        val REFUSED = setOf(400, 403, 409, 422)
    }
}
