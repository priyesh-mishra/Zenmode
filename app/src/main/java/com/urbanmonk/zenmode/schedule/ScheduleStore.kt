package com.urbanmonk.zenmode.schedule

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Durable list of planned focus sessions.
 *
 * Stored as a small JSON array in SharedPreferences rather than a database: the
 * set is tiny (a handful of schedules at most) and JSON keeps the whole thing
 * readable and dependency-free. Ids are handed out from a monotonic counter so
 * that a removed schedule never has its alarm request codes reused by a new one.
 */
class ScheduleStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val lock = Any()

    fun all(): List<ScheduledSession> {
        val raw = prefs.getString(KEY_LIST, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).map { array.getJSONObject(it).toSession() }
        }.getOrDefault(emptyList())
    }

    fun find(id: Int): ScheduledSession? = all().firstOrNull { it.id == id }

    fun add(hour: Int, minute: Int, durationSeconds: Int, repeat: Repeat): ScheduledSession =
        synchronized(lock) {
            val id = prefs.getInt(KEY_NEXT_ID, 1)
            val session = ScheduledSession(id, hour, minute, durationSeconds, repeat)
            val list = all() + session
            prefs.edit()
                .putString(KEY_LIST, list.toJson())
                .putInt(KEY_NEXT_ID, id + 1)
                .apply()
            session
        }

    fun remove(id: Int) = synchronized(lock) {
        val list = all().filterNot { it.id == id }
        prefs.edit().putString(KEY_LIST, list.toJson()).apply()
    }

    private fun List<ScheduledSession>.toJson(): String {
        val array = JSONArray()
        forEach { session ->
            array.put(JSONObject().apply {
                put(FIELD_ID, session.id)
                put(FIELD_HOUR, session.hour)
                put(FIELD_MINUTE, session.minute)
                put(FIELD_DURATION, session.durationSeconds)
                put(FIELD_REPEAT, session.repeat.id)
            })
        }
        return array.toString()
    }

    private fun JSONObject.toSession() = ScheduledSession(
        id = getInt(FIELD_ID),
        hour = getInt(FIELD_HOUR),
        minute = getInt(FIELD_MINUTE),
        durationSeconds = getInt(FIELD_DURATION),
        repeat = Repeat.fromId(optString(FIELD_REPEAT))
    )

    private companion object {
        const val PREFS_NAME = "zen_schedules"
        const val KEY_LIST = "schedules"
        const val KEY_NEXT_ID = "next_id"
        const val FIELD_ID = "id"
        const val FIELD_HOUR = "hour"
        const val FIELD_MINUTE = "minute"
        const val FIELD_DURATION = "duration"
        const val FIELD_REPEAT = "repeat"
    }
}
