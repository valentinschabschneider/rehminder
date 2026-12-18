package com.valentinschabschneider.rehminder.domain

import com.valentinschabschneider.rehminder.data.ReminderRepository
import com.valentinschabschneider.rehminder.data.toDomain
import com.valentinschabschneider.rehminder.data.toEntity
import com.valentinschabschneider.rehminder.domain.PlaceTrigger.Arrive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest

class AnyStoreTest {
    private val sixPm = Instant.parse("2026-12-17T18:00:00Z")
    private val clock = FakeClock(sixPm)
    private val phone = FakePhone()
    private val repository = ReminderRepository(FakeDao(), clock)
    private val engine = ReminderEngine(repository, phone, clock)
    private val anyBilla = AnyStore.chain("BILLA")
    private val milk = Reminder("milk", "Buy milk", anyStore = anyBilla)

    @Test
    fun offersTheChainOnlyWhenSeveralStoresHaveItsName() {
        val names = listOf("BILLA", "BILLA PLUS", "Billa Corso", "SPAR", "Billardtempel Linz", "Billard Café")
        assertEquals(AnyStore.chain("BILLA"), AnyStore.chainIn("billa", names))
        assertNull(AnyStore.chainIn("billa amstetten", names))
        assertNull(AnyStore.chainIn("spar", names))
        assertNull(AnyStore.chainIn("bill", names))
        assertNull(AnyStore.chainIn("b", names))
    }

    @Test
    fun aChainMatchesOnlyStoresOfThatName() {
        assertTrue(anyBilla.matches("BILLA PLUS"))
        assertTrue(anyBilla.matches("Billa"))
        assertFalse(anyBilla.matches("SPAR Supermarkt"))
        assertFalse(anyBilla.matches("Billardtempel Linz"))
        assertTrue(AnyStore.type(StoreType.Supermarket).matches("SPAR Supermarkt"))
    }

    @Test
    fun findsTypesWhileTypingInEnglishAndGerman() {
        assertEquals(listOf(StoreType.Supermarket), StoreType.matching("Supermar"))
        assertEquals(listOf(StoreType.Pharmacy), StoreType.matching("apoth"))
        assertEquals(listOf(StoreType.Bakery), StoreType.matching("Bäckerei"))
        assertEquals(emptyList(), StoreType.matching("Billa"))
        assertEquals(emptyList(), StoreType.matching("su"))
    }

    @Test
    fun survivesTheDatabase() {
        for (store in listOf(anyBilla, AnyStore.type(StoreType.Pharmacy))) {
            val reminder = milk.copy(anyStore = store)
            val entity = reminder.toEntity(createdAt = kotlin.time.Instant.fromEpochMilliseconds(1), updatedAt = kotlin.time.Instant.fromEpochMilliseconds(1))
            assertEquals("arrive", entity.placeTrigger)
            assertNull(entity.placeId)
            assertEquals(reminder, entity.toDomain(null))
        }
    }

    @Test
    fun waitsForAStoreAndStartsThere() = runTest {
        engine.save(milk.copy(deadline = sixPm + 5.hours))
        assertEquals(listOf("milk"), phone.watched)
        assertEquals(emptyList(), phone.shown, "Doesn't start by time alone")
        assertEquals(1, repository.open().toAgenda(clock.time).waitingForPlace.size)

        engine.onPlaceReached(listOf("milk"), Arrive)
        assertEquals(listOf(Alert.Start), phone.shown)
        assertEquals(emptyList(), phone.watched)
    }
}
