package com.valentinschabschneider.rehminder

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.valentinschabschneider.rehminder.account.AndroidGoogleSignIn
import com.valentinschabschneider.rehminder.account.SyncWorker
import com.valentinschabschneider.rehminder.alerts.reminderToOpen
import com.valentinschabschneider.rehminder.calendar.CalendarWorker
import com.valentinschabschneider.rehminder.places.PlaceRefreshWorker
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val container get() = (application as RehminderApplication).container
    private lateinit var permissions: AndroidPermissions

    /** A reminder that an alert asked to show, until the app has shown it. */
    private var toOpen by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        permissions = AndroidPermissions(this)
        val googleSignIn = AndroidGoogleSignIn(this, GOOGLE_WEB_CLIENT_ID)
        if (savedInstanceState == null) open(intent)
        setContent { App(container, permissions, googleSignIn, toOpen, onOpened = { toOpen = null }) }
        PlaceRefreshWorker.schedule(this)
        SyncWorker.schedule(this)
        // Sets the daily summary's alarm again, in case Android dropped it.
        container.dailySummary.set()
        CalendarWorker.schedule(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        open(intent)
    }

    private fun open(intent: Intent) {
        val id = intent.reminderToOpen() ?: return
        toOpen = id
        // Someone who opens a ringing reminder has heard it.
        val app = application as RehminderApplication
        lifecycleScope.launch { app.container.repository.find(id)?.let { app.alerts.silence(it) } }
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
