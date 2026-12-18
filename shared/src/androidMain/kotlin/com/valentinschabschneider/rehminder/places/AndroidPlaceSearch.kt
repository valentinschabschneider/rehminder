package com.valentinschabschneider.rehminder.places

import android.content.Context
import android.util.Log
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.maps.model.LatLng
import com.google.android.libraries.places.api.Places
import com.google.android.libraries.places.api.model.AutocompleteSessionToken
import com.google.android.libraries.places.api.model.CircularBounds
import com.google.android.libraries.places.api.model.Place
import com.google.android.libraries.places.api.net.FetchPlaceRequest
import com.google.android.libraries.places.api.net.FindAutocompletePredictionsRequest
import com.google.android.libraries.places.api.net.PlacesClient
import com.google.android.libraries.places.api.net.SearchByTextRequest
import com.google.android.libraries.places.api.net.SearchNearbyRequest
import com.valentinschabschneider.rehminder.FoundPlace
import com.valentinschabschneider.rehminder.PlaceSearch
import com.valentinschabschneider.rehminder.PlaceSearchSession
import com.valentinschabschneider.rehminder.Suggestion
import com.valentinschabschneider.rehminder.domain.AnyStore
import com.valentinschabschneider.rehminder.domain.GeoPoint
import com.valentinschabschneider.rehminder.domain.STORES_PER_RULE
import com.valentinschabschneider.rehminder.domain.StoreKind
import com.valentinschabschneider.rehminder.domain.distanceTo
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.tasks.await

/** Google's Places API (New). Without an API key in local.properties, the search is turned off. */
class AndroidPlaceSearch(private val context: Context, private val apiKey: String) : PlaceSearch {
    override val isAvailable = apiKey.isNotBlank()

    private val client: PlacesClient by lazy {
        if (!Places.isInitialized()) Places.initializeWithNewPlacesApiEnabled(context, apiKey)
        Places.createClient(context)
    }

    override fun newSession(): PlaceSearchSession = Session(AutocompleteSessionToken.newInstance())

    // Coordinates and address are the cheapest details. The name is kept from when the place was chosen.
    override suspend fun refresh(placeId: String) =
        fetch(placeId, listOf(Place.Field.LOCATION, Place.Field.FORMATTED_ADDRESS), session = null)

    override suspend fun nearby(store: AnyStore, center: GeoPoint, radiusM: Int) = attempt {
        if (!isAvailable) return@attempt null
        val area = CircularBounds.newInstance(LatLng(center.latitude, center.longitude), radiusM.toDouble())
        val fields = listOf(Place.Field.ID, Place.Field.LOCATION, Place.Field.DISPLAY_NAME)
        val places = when (store.kind) {
            StoreKind.Type -> client.searchNearby(
                SearchNearbyRequest.builder(area, fields)
                    .setIncludedTypes(listOf(store.query))
                    .setMaxResultCount(STORES_PER_RULE)
                    .setRankPreference(SearchNearbyRequest.RankPreference.DISTANCE)
                    .build(),
            ).await().places
            // A text search can only prefer an area, so stores further away are dropped below.
            StoreKind.Chain -> client.searchByText(
                SearchByTextRequest.builder(store.query, fields)
                    .setLocationBias(area)
                    .setMaxResultCount(STORES_PER_RULE)
                    .setRankPreference(SearchByTextRequest.RankPreference.DISTANCE)
                    .build(),
            ).await().places
        }
        places.mapNotNull { place ->
            val id = place.id ?: return@mapNotNull null
            val location = place.location ?: return@mapNotNull null
            FoundPlace(id, place.displayName, address = null, GeoPoint(location.latitude, location.longitude))
        }
            .filter { store.matches(it.name.orEmpty()) && it.location.distanceTo(center) <= radiusM }
            .sortedBy { it.location.distanceTo(center) }
    }

    private suspend fun fetch(placeId: String, fields: List<Place.Field>, session: AutocompleteSessionToken?) =
        attempt {
            if (!isAvailable) return@attempt null
            val request = FetchPlaceRequest.builder(placeId, fields).setSessionToken(session).build()
            val place = client.fetchPlace(request).await().place
            val location = place.location ?: return@attempt null
            FoundPlace(placeId, place.displayName, place.formattedAddress, GeoPoint(location.latitude, location.longitude))
        }

    private inner class Session(private val token: AutocompleteSessionToken) : PlaceSearchSession {
        override suspend fun suggest(query: String, near: GeoPoint?) = attempt {
            if (!isAvailable) return@attempt null
            val request = FindAutocompletePredictionsRequest.builder()
                .setQuery(query)
                .setSessionToken(token)
                .apply {
                    if (near != null) {
                        val center = LatLng(near.latitude, near.longitude)
                        setLocationBias(CircularBounds.newInstance(center, BIAS_RADIUS_M))
                        setOrigin(center)
                    }
                }
                .build()
            client.findAutocompletePredictions(request).await().autocompletePredictions.map {
                Suggestion(it.placeId, it.getPrimaryText(null).toString(), it.getSecondaryText(null).toString())
            }
        }

        override suspend fun choose(suggestion: Suggestion) = fetch(
            suggestion.placeId,
            listOf(Place.Field.LOCATION, Place.Field.FORMATTED_ADDRESS, Place.Field.DISPLAY_NAME),
            token,
        )
    }

    private inline fun <T> attempt(block: () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // Only the type and status, because the message can contain what the user typed.
        val status = (e as? ApiException)?.statusCode?.let { " $it" }.orEmpty()
        Log.w("Rehminder", "Place search failed: ${e.javaClass.simpleName}$status")
        null
    }

    private companion object {
        /** Prefers results within about a 20-minute drive. */
        const val BIAS_RADIUS_M = 20_000.0
    }
}
