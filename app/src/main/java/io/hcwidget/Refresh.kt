package io.hcwidget

import android.app.*
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.work.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

const val STALE = 30 * 60 * 1000L
const val PROJECT = "project"
const val AUTH = "Check API key"
private const val CHANNEL = "status"

fun notifications(context: Context): NotificationManager {
    val manager = context.getSystemService(NotificationManager::class.java)
    manager.createNotificationChannel(NotificationChannel(CHANNEL, "Check status", NotificationManager.IMPORTANCE_DEFAULT))
    return manager
}

fun permitted(manager: NotificationManager) = manager.areNotificationsEnabled() &&
    manager.getNotificationChannel(CHANNEL).importance != NotificationManager.IMPORTANCE_NONE

private fun evaluate(context: Context, p: String, data: Snapshot): Boolean {
    val store = Store(context)
    val manager = notifications(context)
    if (!store.alerts(p) || !permitted(manager)) {
        manager.cancel(p, 1)
        return false
    }
    val action = decide(store.previous(p), data)
    when (action) {
        Alert.CLEAR -> manager.cancel(p, 1)
        Alert.KEEP -> return true
        Alert.UPDATE, Alert.RING -> {
            val silent = action == Alert.UPDATE
            if (silent && manager.activeNotifications.none { it.tag == p }) return true
            val intent = Intent(context, Details::class.java).setData(Uri.fromParts("project", p, null))
                .putExtra(PROJECT, p)
            val text = data.issues.take(10).joinToString("\n") { "${it.name} — ${it.state.label}" }
            val notification = Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.pulse)
                .setContentTitle("${store.label(p)} · ${data.title}")
                .setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
                .setOnlyAlertOnce(silent).setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE))
                .build()
            manager.notify(p, 1, notification)
        }
    }
    return true
}

fun schedule(context: Context, p: String) {
    val work = PeriodicWorkRequestBuilder<Refresh>(15, TimeUnit.MINUTES)
        .setInitialDelay(15, TimeUnit.MINUTES)
        .setInputData(workDataOf(PROJECT to p, "periodic" to true)).build()
    WorkManager.getInstance(context).enqueueUniquePeriodicWork("periodic.$p", ExistingPeriodicWorkPolicy.KEEP, work)
}

fun refresh(context: Context, p: String) {
    val work = OneTimeWorkRequestBuilder<Refresh>().setInputData(workDataOf(PROJECT to p)).build()
    WorkManager.getInstance(context).enqueueUniqueWork("now.$p", ExistingWorkPolicy.KEEP, work)
}

fun cleanup(context: Context, p: String) {
    val store = Store(context)
    if (store.widgets(p).isNotEmpty()) return
    store.clear(p)
    notifications(context).cancel(p, 1)
    listOf("periodic", "now", "expiry").forEach {
        WorkManager.getInstance(context).cancelUniqueWork("$it.$p")
    }
}

// Commit a single snapshot for every widget sharing this key. Serialize with widget removal.
fun publish(context: Context, p: String, data: Snapshot) {
    val store = Store(context)
    if (store.widgets(p).isEmpty()) return
    val evaluated = try { evaluate(context, p, data) } catch (_: SecurityException) { false }
    store.save(p, data, evaluated)
    val work = OneTimeWorkRequestBuilder<Refresh>()
        .setInputData(workDataOf(PROJECT to p, "redraw" to true))
        .setInitialDelay((data.time + STALE - System.currentTimeMillis()).coerceAtLeast(0), TimeUnit.MILLISECONDS)
        .build()
    WorkManager.getInstance(context).enqueueUniqueWork("expiry.$p", ExistingWorkPolicy.REPLACE, work)
}

suspend fun redraw(context: Context, p: String) {
    val manager = GlanceAppWidgetManager(context)
    Store(context).widgets(p).forEach { id ->
        val glanceId = try { manager.getGlanceIdBy(id) } catch (_: IllegalArgumentException) { return@forEach }
        updateWidget(context, glanceId)
    }
}

class Refresh(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val p = inputData.getString(PROJECT) ?: return Result.failure()
        val store = Store(applicationContext)
        if (store.widgets(p).isEmpty()) return Result.success()
        // Periodic and manual requests share the same unique fetch job.
        if (inputData.getBoolean("periodic", false)) {
            refresh(applicationContext, p)
            return Result.success()
        }
        if (!inputData.getBoolean("redraw", false)) {
            val started = System.currentTimeMillis()
            val result = withContext(Dispatchers.IO) { runCatching { fetch(store.key(p)) } }
            withContext(Dispatchers.Main) {
                if (store.widgets(p).isNotEmpty() && (store.snapshot(p)?.time ?: 0) < started) {
                    result.fold({ publish(applicationContext, p, it) }, {
                        store.failure(p, if (it is BadKey) AUTH else "Refresh failed")
                    })
                }
            }
        }
        redraw(applicationContext, p)
        return Result.success()
    }
}
