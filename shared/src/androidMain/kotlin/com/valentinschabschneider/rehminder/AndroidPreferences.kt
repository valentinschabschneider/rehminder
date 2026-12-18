package com.valentinschabschneider.rehminder

import android.content.Context
import androidx.core.content.edit

class AndroidPreferences(context: Context) : Preferences {
    private val stored = context.getSharedPreferences("preferences", Context.MODE_PRIVATE)

    override var tutorialDone: Boolean
        get() = stored.getBoolean(TUTORIAL_DONE, false)
        set(value) = stored.edit { putBoolean(TUTORIAL_DONE, value) }

    private companion object {
        const val TUTORIAL_DONE = "tutorial_done"
    }
}
