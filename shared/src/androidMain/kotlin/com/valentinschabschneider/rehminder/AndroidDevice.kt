package com.valentinschabschneider.rehminder

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.net.Uri
import android.text.format.DateFormat
import android.text.format.DateUtils
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.Granularity
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.valentinschabschneider.rehminder.domain.GeoPoint
import com.valentinschabschneider.rehminder.domain.Place
import com.valentinschabschneider.rehminder.domain.googleMapsUrl
import java.util.Date
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.tasks.await

class AndroidDevice(private val context: Context) : Device {
    override fun formatTime(time: Instant): String =
        DateFormat.getTimeFormat(context).format(Date(time.toEpochMilliseconds()))

    override fun formatDate(time: Instant): String = DateUtils.formatDateTime(
        context,
        time.toEpochMilliseconds(),
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_ALL,
    )

    override fun formatDay(time: Instant): String = DateUtils.formatDateTime(
        context,
        time.toEpochMilliseconds(),
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NO_YEAR or DateUtils.FORMAT_ABBREV_MONTH,
    )

    override fun mapUri(place: Place): String = place.googleMapsUrl() ?: run {
        // Without a Google place ID, only the coordinates are reliable. A name like "Home" would find a store.
        val position = "${place.location.latitude},${place.location.longitude}"
        "geo:$position?q=$position(${Uri.encode(place.name)})"
    }

    @SuppressLint("MissingPermission") // The screen asks for the permission first.
    override suspend fun currentLocation(): GeoPoint? = orNull {
        val request = CurrentLocationRequest.Builder()
            .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
            .setDurationMillis(20.seconds.inWholeMilliseconds)
            .build()
        LocationServices.getFusedLocationProviderClient(context).getCurrentLocation(request, null).await()
            ?.let { GeoPoint(it.latitude, it.longitude) }
    }

    @SuppressLint("MissingPermission") // Checked first.
    override suspend fun roughLocation(): GeoPoint? {
        val allowed = listOf(ACCESS_COARSE_LOCATION, ACCESS_FINE_LOCATION)
            .any { context.checkSelfPermission(it) == PERMISSION_GRANTED }
        if (!allowed) return null
        return orNull {
            val request = CurrentLocationRequest.Builder()
                .setPriority(Priority.PRIORITY_BALANCED_POWER_ACCURACY)
                .setGranularity(Granularity.GRANULARITY_COARSE)
                .setMaxUpdateAgeMillis(1.hours.inWholeMilliseconds)
                .setDurationMillis(5.seconds.inWholeMilliseconds)
                .build()
            LocationServices.getFusedLocationProviderClient(context).getCurrentLocation(request, null).await()
                ?.let { GeoPoint(it.latitude, it.longitude).roughly() }
        }
    }
}

internal inline fun <T> orNull(block: () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}
