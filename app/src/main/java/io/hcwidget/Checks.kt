package io.hcwidget

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection

const val GREEN = 0xff74e6ae.toInt()
const val AMBER = 0xffffce77.toInt()
const val RED = 0xffff978e.toInt()
const val GRAY = 0xffbccdc7.toInt()

enum class State(val label: String, val color: Int) {
    DOWN("Down", RED), GRACE("In grace", AMBER), UNKNOWN("Unknown", AMBER),
    NEW("Awaiting first ping", AMBER), UP("OK", GREEN), PAUSED("Paused", GRAY)
}

data class Check(val id: String, val name: String, val state: State)
data class Snapshot(val checks: List<Check>, val time: Long) {
    val issues = checks.filter { it.state < State.UP }
    val ok: Int = checks.count { it.state == State.UP }
    val active: Int = issues.size + ok
    val paused = checks.size - active
    val color = issues.firstOrNull()?.state?.color ?: if (ok > 0) GREEN else GRAY
    val shortCount = "$ok of $active OK"
    val title = when {
        checks.isEmpty() -> "No checks"
        active == 0 -> "All checks paused"
        issues.isNotEmpty() && active == 1 -> "0 of 1 check is OK"
        issues.isNotEmpty() -> "$ok of $active checks are OK"
        active == 1 -> "1 check is OK"
        paused > 0 -> "All active checks are OK"
        else -> "All checks are OK"
    }
    val breakdown = buildList {
        if (active > 0 && issues.isEmpty()) add("$active active " + if (active == 1) "check" else "checks")
        issues.groupingBy { it.state }.eachCount().forEach { (state, n) ->
            add("$n " + if (state == State.NEW) "new" else state.label.lowercase())
        }
        if (paused > 0) add("$paused paused")
    }.joinToString(" · ")

    fun encode(): String {
        val rows = JSONArray()
        checks.forEach {
            rows.put(JSONObject().put("unique_key", it.id).put("name", it.name).put("status", it.state.name))
        }
        return JSONObject().put("checks", rows).put("time", time).toString()
    }
}

enum class Alert { CLEAR, RING, UPDATE, KEEP }

fun decide(previous: Snapshot?, current: Snapshot): Alert {
    if (current.issues.isEmpty()) return Alert.CLEAR
    if (previous?.checks == current.checks) return Alert.KEEP
    val before = previous?.issues.orEmpty().associate { it.id to it.state }
    return if (current.issues.any {
        val old = before[it.id]
        old == null || (it.state <= State.GRACE && it.state < old)
    }) Alert.RING else Alert.UPDATE
}

class BadKey : IOException()

fun parse(json: String, fetchedAt: Long? = null): Snapshot {
    val root = JSONObject(json)
    val rows = root.getJSONArray("checks")
    val seen = mutableSetOf<String>()
    val checks = List(rows.length()) { index ->
        val row = rows.getJSONObject(index)
        if (!row.has("unique_key") && row.has("uuid")) throw BadKey()
        val id = row.getString("unique_key")
        require(id.isNotBlank() && seen.add(id))
        val name = row.optString("name").ifBlank { row.optString("slug").ifBlank { "Unnamed check" } }
        val status = row.getString("status")
        Check(id, name, State.entries.find { it.name.equals(status, true) } ?: State.UNKNOWN)
    }.sortedWith(compareBy({ it.state }, { it.name.lowercase() }, { it.id }))
    return Snapshot(checks, fetchedAt ?: root.getLong("time"))
}

fun keyInput(raw: String?): String? = raw?.trim()?.takeIf {
    it.isNotEmpty() && it.all { c -> c in '!'..'~' } && ':' !in it && '/' !in it
}

fun fetch(key: String): Snapshot {
    val connection = URL("https://healthchecks.io/api/v3/checks/").openConnection() as HttpsURLConnection
    try {
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        connection.connectTimeout = 10000
        connection.readTimeout = 15000
        connection.setRequestProperty("X-Api-Key", key)
        when (connection.responseCode) {
            401, 403 -> throw BadKey()
            200 -> return parse(connection.inputStream.bufferedReader().use { it.readText() }, System.currentTimeMillis())
            else -> throw IOException()
        }
    } finally {
        connection.disconnect()
    }
}
