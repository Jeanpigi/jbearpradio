package com.example.jbearpradio.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.jbearpradio.MainActivity
import com.example.jbearpradio.PlayerState
import com.example.jbearpradio.R
import com.example.jbearpradio.RadioService

class RadioWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { updateWidget(context, appWidgetManager, it) }
    }

    companion object {
        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, RadioWidgetProvider::class.java))
            ids.forEach { updateWidget(context, manager, it) }
        }

        private fun updateWidget(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val state = RadioService.state.value
            val songName = RadioService.songName.value
            val isActive = state == PlayerState.PLAYING || state == PlayerState.BUFFERING

            val views = RemoteViews(context.packageName, R.layout.widget_radio)
            views.setTextViewText(
                R.id.widget_song,
                songName.ifEmpty { context.getString(R.string.widget_default_song) }
            )
            views.setImageViewResource(
                R.id.widget_toggle,
                if (isActive) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
            )
            views.setContentDescription(
                R.id.widget_toggle,
                context.getString(if (isActive) R.string.widget_stop_cd else R.string.widget_play_cd)
            )

            val toggleIntent = Intent(context, RadioService::class.java).apply {
                action = if (isActive) RadioService.ACTION_STOP else RadioService.ACTION_PLAY
            }
            val togglePendingIntent = PendingIntent.getService(
                context, 100, toggleIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_toggle, togglePendingIntent)

            val openPendingIntent = PendingIntent.getActivity(
                context, 101, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_title, openPendingIntent)

            manager.updateAppWidget(widgetId, views)
        }
    }
}
