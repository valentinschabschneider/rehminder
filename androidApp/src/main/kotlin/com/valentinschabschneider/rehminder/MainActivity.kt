package com.valentinschabschneider.rehminder

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import com.valentinschabschneider.rehminder.account.AndroidGoogleSignIn
import com.valentinschabschneider.rehminder.account.SyncWorker
import com.valentinschabschneider.rehminder.calendar.CalendarWorker
import com.valentinschabschneider.rehminder.places.PlaceRefreshWorker
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val container get() = (application as RehminderApplication).container
    private lateinit var permissions: AndroidPermissions

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        permissions = AndroidPermissions(this)
        val googleSignIn = AndroidGoogleSignIn(this, GOOGLE_WEB_CLIENT_ID)
        setContent { App(container, permissions, googleSignIn) }
        PlaceRefreshWorker.schedule(this)
        SyncWorker.schedule(this)
        // Sets the daily summary's alarm again, in case Android dropped it.
        container.dailySummary.set()
        CalendarWorker.schedule(this)
    }

    override fun onResume() {
        super.onResume()
        permissions.refresh()
        // Permissions may have changed, which decides whether places can be watched.
        lifecycleScope.launch {
            container.eventFollower.follow()
            container.engine.refresh()
        }
        container.account.onAppOpened()
    }
}
