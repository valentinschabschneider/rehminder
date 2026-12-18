package com.valentinschabschneider.rehminder

import android.Manifest.permission.ACCESS_BACKGROUND_LOCATION
import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.Manifest.permission.POST_NOTIFICATIONS
import android.Manifest.permission.READ_CALENDAR
import android.Manifest.permission.READ_CONTACTS
import android.net.Uri
import android.provider.ContactsContract
import androidx.activity.result.contract.ActivityResultContracts.PickContact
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

    private var onContact: (PickedContact?) -> Unit = {}
    private val contactLauncher = activity.registerForActivityResult(PickContact()) { uri ->
        onContact(uri?.let(::readContact))
    }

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

    override fun pickContact(onResult: (PickedContact?) -> Unit) {
        onContact = onResult
        // The birthday needs the contacts permission. Without it, the name still comes from the picked contact.
        if (isGranted(READ_CONTACTS)) contactLauncher.launch(null)
        else request(READ_CONTACTS) { contactLauncher.launch(null) }
    }

    private fun readContact(uri: Uri): PickedContact? {
        val resolver = activity.contentResolver
        val columns = arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME)
        val (id, name) = resolver.query(uri, columns, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) null else cursor.getLong(0) to cursor.getString(1)
        } ?: return null
        if (!isGranted(READ_CONTACTS)) return PickedContact(name.orEmpty())
        val birthday = resolver.query(
            ContactsContract.Data.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Event.START_DATE),
            "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ? AND " +
                "${ContactsContract.CommonDataKinds.Event.TYPE} = ?",
            arrayOf(
                id.toString(),
                ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE,
                ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY.toString(),
            ),
            null,
        )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        val (month, day) = parseBirthday(birthday) ?: (null to null)
        return PickedContact(name.orEmpty(), month, day)
    }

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

/** Contacts store birthdays as "1990-03-03", or "--03-03" without the year. */
internal fun parseBirthday(stored: String?): Pair<Int, Int>? {
    val match = stored?.let { Regex("""(?:\d{4}|-)-(\d{2})-(\d{2})""").find(it) } ?: return null
    return match.groupValues[1].toInt() to match.groupValues[2].toInt()
}
