package com.vexora.assistant.core.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.vexora.assistant.MainActivity
import com.vexora.assistant.R

class VexoraCommandWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { id ->
            val views = RemoteViews(context.packageName, R.layout.vexora_command_widget)
            val voice = Intent(context, MainActivity::class.java).putExtra("vexora_widget_voice", true)
            val open = Intent(context, MainActivity::class.java)
            views.setOnClickPendingIntent(R.id.widget_voice, PendingIntent.getActivity(context, id * 2, voice, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            views.setOnClickPendingIntent(R.id.widget_open, PendingIntent.getActivity(context, id * 2 + 1, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            manager.updateAppWidget(id, views)
        }
    }
}
