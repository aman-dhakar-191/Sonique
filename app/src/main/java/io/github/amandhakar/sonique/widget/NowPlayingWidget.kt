package io.github.amandhakar.sonique.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.KeyEvent
import android.widget.RemoteViews
import io.github.amandhakar.sonique.R
import io.github.amandhakar.sonique.playback.QueueStore
import io.github.amandhakar.sonique.playback.ResumeReceiver
import io.github.amandhakar.sonique.source.Track
import io.github.amandhakar.sonique.ui.MainActivity

/** The now playing widget, 2 x 1 and 4 x 2. The player service pushes changes to it. */
class NowPlayingWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        // Added to the home screen, or the phone restarted: show what would resume.
        val saved = QueueStore(context).load()
        update(context, saved?.let { it.tracks[it.index] }, isPlaying = false, cover = null)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        onUpdate(context, manager, intArrayOf(id))

    companion object {
        fun update(context: Context, track: Track?, isPlaying: Boolean, cover: Bitmap?) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, NowPlayingWidget::class.java))
            if (ids.isEmpty()) return
            val small = views(context, R.layout.widget_small, track, isPlaying)
            val large = views(context, R.layout.widget_large, track, isPlaying)
            large.setOnClickPendingIntent(R.id.widget_previous, button(context, KeyEvent.KEYCODE_MEDIA_PREVIOUS))
            large.setOnClickPendingIntent(R.id.widget_next, button(context, KeyEvent.KEYCODE_MEDIA_NEXT))
            if (cover != null) large.setImageViewBitmap(R.id.widget_cover, cover)
            for (id in ids) {
                val views =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        RemoteViews(mapOf(SizeF(110f, 40f) to small, SizeF(250f, 100f) to large))
                    } else {
                        val height = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
                        if (height in 1 until 100) small else large
                    }
                manager.updateAppWidget(id, views)
            }
        }

        private fun views(context: Context, layout: Int, track: Track?, isPlaying: Boolean): RemoteViews =
            RemoteViews(context.packageName, layout).apply {
                setTextViewText(R.id.widget_title, track?.title ?: context.getString(R.string.widget_nothing))
                setTextViewText(R.id.widget_artist, track?.artist ?: context.getString(R.string.widget_open))
                setImageViewResource(R.id.widget_play, if (isPlaying) R.drawable.widget_ic_pause else R.drawable.widget_ic_play)
                setContentDescription(R.id.widget_play, context.getString(if (isPlaying) R.string.widget_pause else R.string.widget_play))
                val open =
                    PendingIntent.getActivity(
                        context,
                        1,
                        Intent(context, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
                            .putExtra(MainActivity.EXTRA_OPEN_PLAYER, track != null),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    )
                setOnClickPendingIntent(android.R.id.background, open)
                // With nothing to play, the button opens the app instead.
                setOnClickPendingIntent(
                    R.id.widget_play,
                    if (track == null) open else button(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE),
                )
            }

        private fun button(context: Context, keyCode: Int): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                keyCode,
                Intent(Intent.ACTION_MEDIA_BUTTON)
                    .setComponent(ComponentName(context, ResumeReceiver::class.java))
                    .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, keyCode)),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
    }
}
