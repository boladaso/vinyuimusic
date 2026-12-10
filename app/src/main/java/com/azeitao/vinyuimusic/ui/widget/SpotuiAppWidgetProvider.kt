package com.azeitao.vinyuimusic.ui.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.azeitao.vinyuimusic.R

class SpotuiAppWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateAppWidget(context, appWidgetManager, appWidgetId)
        }
    }

    private fun updateAppWidget(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int
    ) {
        val views = RemoteViews(context.packageName, R.layout.widget_music_player)

        val songTitle = context.getString(R.string.widget_no_song_title)
        val songArtist = context.getString(R.string.widget_no_song_artist)

        views.setTextViewText(R.id.widget_song_title, songTitle)
        views.setTextViewText(R.id.widget_song_artist, songArtist)
        views.setImageViewResource(R.id.widget_btn_play_pause, R.drawable.ic_playing)

        // Abrir o app ao tocar no widget
        val intent = Intent(context, com.azeitao.vinyuimusic.MainActivity::class.java)
            .setAction("android.intent.action.MAIN")
            .addCategory("android.intent.category.LAUNCHER")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pending = android.app.PendingIntent.getActivity(
            context, 0, intent,
            android.app.PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_album_art, pending)
        views.setOnClickPendingIntent(R.id.widget_song_title, pending)
        views.setOnClickPendingIntent(R.id.widget_btn_play_pause, pending)

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }
}
