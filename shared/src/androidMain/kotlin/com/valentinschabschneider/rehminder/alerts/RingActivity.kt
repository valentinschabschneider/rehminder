package com.valentinschabschneider.rehminder.alerts

import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.valentinschabschneider.rehminder.domain.SNOOZE_RING
import com.valentinschabschneider.rehminder.ui.ring.RingScreen
import kotlin.time.Clock
import kotlinx.coroutines.launch

/** Shows ringing reminders over the lock screen, one after the other. */
class RingActivity : ComponentActivity() {
    private var ids by mutableStateOf(emptyList<String>())

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        add(intent)
        val container = owner.container

        setContent {
            val reminders by container.repository.reminders.collectAsStateWithLifecycle(null)
            val loaded = reminders ?: return@setContent
            val now = Clock.System.now()
            // Reminders that were handled elsewhere, such as in the notification, disappear here too.
            val ringing = ids.mapNotNull { id -> loaded.find { it.id == id && !it.isDone && !it.isSnoozed(now) } }
            val reminder = ringing.firstOrNull()
            if (reminder == null) {
                LaunchedEffect(Unit) { finish() }
                return@setContent
            }
            RingScreen(
                reminder,
                container.device,
                onDone = { lifecycleScope.launch { container.engine.setDone(reminder.id, true) } },
                onAgain = { lifecycleScope.launch { container.engine.snooze(reminder.id, SNOOZE_RING) } },
                onOpen = { open(reminder.id) },
            )
        }
    }

    /** The app can't show over the lock screen, so the phone has to be unlocked first. */
    private fun open(reminderId: String) {
        val keyguard = getSystemService(KeyguardManager::class.java)
        val start = {
            startActivity(openReminderIntent(this, reminderId))
            finish()
        }
        if (!keyguard.isKeyguardLocked) return start()
        keyguard.requestDismissKeyguard(
            this,
            object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() = start()
            },
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        add(intent)
    }

    private fun add(intent: Intent) {
        val id = intent.data?.schemeSpecificPart ?: return
        ids = ids - id + id
    }

    companion object {
        internal fun intent(context: Context, reminderId: String): PendingIntent {
            val intent = Intent(Intent.ACTION_VIEW, "reminder:$reminderId".toUri(), context, RingActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
        }
    }
}
