package com.valentinschabschneider.rehminder

import android.Manifest.permission.ACCESS_BACKGROUND_LOCATION
import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.Manifest.permission.POST_NOTIFICATIONS
import android.Manifest.permission.READ_CALENDAR
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.location.LocationManager
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import com.google.android.gms.common.api.ResolvableApiException
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.LocationSettingsRequest
import com.google.android.gms.location.Priority

/** Create it together with the activity, and call [refresh] whenever the user returns to the app. */
class AndroidPermissions(private val activity: ComponentActivity) : DevicePermissions {
    private val notificationManager = activity.getSystemService(NotificationManager::class.java)
    private val locationManager = activity.getSystemService(LocationManager::class.java)

    override var notifications by mutableStateOf(false)
        private set
    override var location by mutableStateOf(false)
        private set
    override var backgroundLocation by mutableStateOf(false)
        private set
    override var locationTurnedOn by mutableStateOf(false)
        private set
    override var ringOverLockScreen by mutableStateOf(false)
        private set
    override var calendar by mutableStateOf(false)
        private set

    private var onResult: (Boolean) -> Unit = {}
    private var couldExplain = false

    private val launcher = activity.registerForActivityResult(RequestMultiplePermissions()) { results ->
        refresh()
        val permission = results.keys.firstOrNull { it != ACCESS_COARSE_LOCATION }
        if (permission != null) {
            val granted = isGranted(permission)
            // Android stops asking after two refusals. Only the settings can change it then.
            val blocked = !granted && !couldExplain && !activity.shouldShowRequestPermissionRationale(permission)
            if (blocked) openAppSettings()
            onResult(granted)
        }
    }

    private val turnOnLauncher = activity.registerForActivityResult(StartIntentSenderForResult()) { refresh() }

    fun refresh() {
        notifications = notificationManager.areNotificationsEnabled()
        location = isGranted(ACCESS_FINE_LOCATION)
        backgroundLocation = isGranted(ACCESS_BACKGROUND_LOCATION)
        // Android refuses to watch places without the network provider, which is Google's location accuracy setting.
        locationTurnedOn = locationManager.isLocationEnabled &&
            locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        ringOverLockScreen = Build.VERSION.SDK_INT < 34 || notificationManager.canUseFullScreenIntent()
        calendar = isGranted(READ_CALENDAR)
    }

    override fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && !isGranted(POST_NOTIFICATIONS)) {
            request(POST_NOTIFICATIONS)
        } else {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            activity.startActivity(intent.putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName))
        }
    }

    override fun requestLocation(onResult: (Boolean) -> Unit) =
        request(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION, onResult = onResult)

    override fun requestBackgroundLocation() = request(ACCESS_BACKGROUND_LOCATION)

    override fun turnOnLocation() {
        val location = LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 10_000).build()
        val request = LocationSettingsRequest.Builder().addLocationRequest(location).setAlwaysShow(true).build()
        LocationServices.getSettingsClient(activity).checkLocationSettings(request).addOnCompleteListener { result ->
            val problem = result.exception
            if (problem is ResolvableApiException) {
                // Android's own dialog, which turns on everything that is missing.
                turnOnLauncher.launch(IntentSenderRequest.Builder(problem.resolution).build())
            } else {
                activity.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            }
        }
    }

    @SuppressLint("InlinedApi") // Always allowed, and therefore never requested, before Android 14.
    override fun requestRingOverLockScreen() = openSettings(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)

    override fun requestCalendar(onResult: (Boolean) -> Unit) = request(READ_CALENDAR, onResult = onResult)

    private fun request(vararg permissions: String, onResult: (Boolean) -> Unit = {}) {
        this.onResult = onResult
        couldExplain = activity.shouldShowRequestPermissionRationale(permissions.first())
        launcher.launch(arrayOf(*permissions))
    }

    private fun openAppSettings() = openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)

    private fun openSettings(action: String) =
        activity.startActivity(Intent(action, "package:${activity.packageName}".toUri()))

    private fun isGranted(permission: String) = activity.checkSelfPermission(permission) == PERMISSION_GRANTED
}
