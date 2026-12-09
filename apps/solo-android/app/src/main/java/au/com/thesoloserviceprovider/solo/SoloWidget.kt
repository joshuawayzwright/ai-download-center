package au.com.thesoloserviceprovider.solo

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/**
 * The home-screen widget: "New chat" and "Voice" buttons that open SOLO AI. It shows no
 * conversation content and never updates in the background.
 */
class SoloWidget : AppWidgetProvider() {
  override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
    for (id in ids) manager.updateAppWidget(id, views(context))
  }

  companion object {
    fun views(context: Context): RemoteViews = RemoteViews(context.packageName, R.layout.widget_solo).apply {
      setOnClickPendingIntent(R.id.widget_new_chat, open(context, LaunchRequest.ACTION_NEW_CHAT, 1))
      setOnClickPendingIntent(R.id.widget_voice, open(context, LaunchRequest.ACTION_VOICE, 2))
    }

    fun intent(context: Context, action: String): Intent = Intent(context, MainActivity::class.java)
      .setAction(action)
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    private fun open(context: Context, action: String, code: Int): PendingIntent =
      PendingIntent.getActivity(context, code, intent(context, action), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
  }
}
