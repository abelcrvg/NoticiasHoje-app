package com.abelcrvg.noticiashoje.data

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.abelcrvg.noticiashoje.MainActivity

/** Extra do intent da notificação: abrir já no filtro ★ Seguindo. */
const val EXTRA_OPEN_FOLLOWING = "abrir_seguindo"

private const val CHANNEL_ID = "palavras_seguidas"
private const val NOTIFICATION_ID = 1001

/** true se o app pode postar notificações agora (permissão do Android 13+). */
fun canPostNotifications(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED

/**
 * Uma única notificação agregada por atualização, com as notícias novas
 * que casaram com palavras seguidas. Tocar abre o app no filtro Seguindo.
 * Sem permissão, não posta nada.
 */
fun notifyKeywordMatches(
    context: Context,
    matches: List<Pair<NewsItem, String>>
) {
    if (matches.isEmpty() || !canPostNotifications(context)) return
    val appContext = context.applicationContext
    val manager =
        appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    if (manager.getNotificationChannel(CHANNEL_ID) == null) {
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "Palavras seguidas",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description =
                    "Avisa quando aparece notícia nova com uma palavra seguida."
            }
        )
    }

    val intent = Intent(appContext, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_CLEAR_TOP or
            Intent.FLAG_ACTIVITY_SINGLE_TOP
        putExtra(EXTRA_OPEN_FOLLOWING, true)
    }
    val pendingIntent = PendingIntent.getActivity(
        appContext,
        NOTIFICATION_ID,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val title = if (matches.size == 1) {
        "Notícia nova sobre “${matches.first().second}”"
    } else {
        "${matches.size} notícias novas sobre suas palavras seguidas"
    }
    val lines = matches.take(5).map { (item, keyword) ->
        "★ $keyword — ${item.title} (${item.sourceName})"
    }
    val bigText = (lines + if (matches.size > lines.size) {
        listOf("e mais ${matches.size - lines.size}…")
    } else {
        emptyList()
    }).joinToString("\n")

    val notification = Notification.Builder(appContext, CHANNEL_ID)
        .setSmallIcon(android.R.drawable.stat_notify_chat)
        .setContentTitle(title)
        .setContentText(matches.first().first.title)
        .setStyle(Notification.BigTextStyle().bigText(bigText))
        .setContentIntent(pendingIntent)
        .setAutoCancel(true)
        .build()
    manager.notify(NOTIFICATION_ID, notification)
}
