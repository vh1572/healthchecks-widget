package io.hcwidget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.*
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.*
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.layout.*
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.*
import androidx.glance.unit.ColorProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Active Glance sessions need observable state to re-read the shared project cache.
private val revision = longPreferencesKey("revision")

suspend fun updateWidget(context: Context, id: GlanceId) {
    updateAppWidgetState(context, id) { it[revision] = (it[revision] ?: 0L) + 1 }
    Widget().update(context, id)
}

class Receiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = Widget()
}

class Flip : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Store(context).toggle(GlanceAppWidgetManager(context).getAppWidgetId(glanceId))
        updateWidget(context, glanceId)
    }
}

class Reload : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Store(context).project(GlanceAppWidgetManager(context).getAppWidgetId(glanceId))?.let { refresh(context, it) }
    }
}

class Widget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent { Panel(context, GlanceAppWidgetManager(context).getAppWidgetId(id)) }
    }

    override suspend fun onDelete(context: Context, glanceId: GlanceId) = withContext(Dispatchers.Main) {
        val store = Store(context)
        val id = GlanceAppWidgetManager(context).getAppWidgetId(glanceId)
        val p = store.project(id)
        store.remove(id)
        if (p != null) cleanup(context, p)
    }
}

@Composable
private fun Label(value: String, color: Int = GRAY, size: Int = 14, modifier: GlanceModifier = GlanceModifier,
                  lines: Int = 1, center: Boolean = false) {
    Text(value, modifier, style = TextStyle(color = ColorProvider(Color(color)), fontSize = size.sp,
        fontWeight = if (size >= 18) FontWeight.Bold else FontWeight.Normal,
        textAlign = if (center) TextAlign.Center else TextAlign.Start), maxLines = lines)
}

@Composable
private fun Edge(back: Boolean) {
    Box(GlanceModifier.width(48.dp).fillMaxHeight().background(Color(0xff304541))
        .semantics { contentDescription = if (back) "Show summary" else "Show details" }
        .clickable(actionRunCallback<Flip>()), contentAlignment = Alignment.Center) {
        Label(if (back) "<<" else ">>", size = 20)
    }
}

@Composable
private fun Panel(context: Context, id: Int) {
    currentState(revision)
    val store = Store(context)
    val p = store.project(id).orEmpty()
    val data = store.snapshot(p)
    val details = store.details(id)
    val error = store.error(p)
    val stale = data != null && System.currentTimeMillis() - data.time >= STALE
    val compact = LocalSize.current.height < 210.dp || LocalSize.current.width < 300.dp ||
        context.resources.configuration.fontScale > 1.2f
    val config = actionStartActivity(Intent(context, Setup::class.java)
        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
    val muted = stale || error == AUTH
    val color = if (muted || data == null) GRAY else data.color
    val stamp = data?.let {
        DateUtils.formatDateTime(context, it.time, DateUtils.FORMAT_SHOW_TIME or
            if (DateUtils.isToday(it.time)) 0 else DateUtils.FORMAT_SHOW_DATE)
    }.orEmpty()
    val message = when {
        p.isEmpty() -> "Set up widget"
        error == AUTH -> AUTH
        stale -> "Data is stale"
        data == null -> error ?: "Loading checks…"
        compact && data.issues.isNotEmpty() -> data.shortCount
        else -> data.title
    }
    Row(GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(Color(0xff12211f))) {
        if (details) Edge(true)
        Column(GlanceModifier.defaultWeight().fillMaxHeight().padding(start = 12.dp, end = 8.dp)) {
            val main = GlanceModifier.defaultWeight().fillMaxWidth()
            if (details && data != null && data.checks.isNotEmpty() && error != AUTH) {
                LazyColumn(main) {
                    items(data.checks.size) { i ->
                        val check = data.checks[i]
                        Row(GlanceModifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
                            Label(check.name, -1, modifier = GlanceModifier.defaultWeight()
                                .semantics { contentDescription = check.name })
                            Label(check.state.label, if (stale) GRAY else check.state.color,
                                modifier = GlanceModifier.width(84.dp), lines = 2)
                        }
                    }
                }
            } else {
                Column(if (p.isEmpty() || error == AUTH) main.clickable(config) else main,
                    verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
                    if (!compact && color != GRAY) Label(if (color == GREEN) "✓" else "!", color, 30)
                    Label(message, color, if (compact) 18 else 24, lines = 2, center = true)
                    if (data != null && error != AUTH) {
                        Label(if (stale) "Last result · ${data.shortCount}" else data.breakdown,
                            lines = if (compact) 1 else 2, center = true)
                    }
                }
            }
            Row(GlanceModifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                val status = listOfNotNull(if (stale) "Stale" else null, error ?: store.label(p), stamp)
                Label(status.joinToString(" · "), size = 12, modifier = GlanceModifier.defaultWeight()
                    .clickable(config), lines = 2)
                Box(GlanceModifier.size(48.dp).semantics { contentDescription = "Refresh" }
                    .clickable(actionRunCallback<Reload>()), contentAlignment = Alignment.Center) {
                    Label("↻", size = 24)
                }
            }
        }
        if (!details) Edge(false)
    }
}
