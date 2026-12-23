package io.github.amandhakar.sonique.playback

import android.content.Context
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaButtonReceiver

/**
 * Lets the play button on earbuds (or the widget) start Sonique again after Android has closed it. It only
 * starts the player when there is a saved queue to resume, because a started player must show a notification.
 */
@OptIn(UnstableApi::class)
class ResumeReceiver : MediaButtonReceiver() {
    override fun shouldStartForegroundService(context: Context, intent: Intent): Boolean = QueueStore(context).exists
}
