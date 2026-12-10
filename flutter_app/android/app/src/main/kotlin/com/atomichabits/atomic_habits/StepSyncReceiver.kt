package com.atomichabits.atomic_habits

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.database.Cursor
import android.net.Uri
import android.os.Handler
import android.os.Looper
import io.flutter.plugin.common.MethodChannel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class StepSyncReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != StepSyncBridge.ACTION_SYNC_STEPS) return
        if (StepSyncBridge.isDynamicReceiverActive) return
        val appCtx = context.applicationContext
        StepSyncBridge.saveIncomingIntent(appCtx, intent)
        StepSyncBridge.syncBackgroundAndNotify(appCtx)
    }
}

object StepSyncBridge {
    const val PREFS_NAME = "step_tracker_bridge"
    const val STEP_TRACKER_PACKAGE = "com.steptracker.Step_Tracker.steps_tracker"
    const val ACTION_SYNC_STEPS = "com.atomichabits.atomic_habits.ACTION_SYNC_STEPS"
    const val ACTION_ATOMIC_HABITS_LINK =
        "com.steptracker.Step_Tracker.steps_tracker.ACTION_ATOMIC_HABITS_LINK"
    val PROVIDER_URI: Uri = Uri.parse(
        "content://com.steptracker.Step_Tracker.steps_tracker.stepdataprovider/daily"
    )

    private const val KEY_DATE = "date"
    private const val KEY_TODAY_STEPS = "today_steps"
    private const val KEY_DAILY_GOAL = "daily_goal"
    private const val KEY_GOAL_REACHED = "goal_reached"
    private const val KEY_CONNECTED = "connected"
    private const val KEY_UPDATED_AT = "updated_at"
    private const val KEY_AWAITING_PROVIDER_SYNC = "awaiting_provider_sync"
    private const val KEY_PENDING_CONNECTED = "pending_connected"

    @Volatile
    var activeWidgetChannel: MethodChannel? = null

    @Volatile
    var isDynamicReceiverActive: Boolean = false

    private val mainHandler = Handler(Looper.getMainLooper())

    fun syncBackgroundAndNotify(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val connected = prefs.getBoolean(KEY_CONNECTED, false)
        val date = prefs.getString(KEY_DATE, null) ?: todayDateStr()
        val todaySteps = prefs.getInt(KEY_TODAY_STEPS, 0).coerceAtLeast(0)
        val dailyGoal = prefs.getInt(KEY_DAILY_GOAL, 10000).let { if (it > 0) it else 10000 }
        val goalReached = prefs.getBoolean(KEY_GOAL_REACHED, false)
        val isFlutterAlive = activeWidgetChannel != null
        WidgetStore.syncStepTrackerState(
            context = context,
            connected = connected,
            date = date,
            todaySteps = todaySteps,
            dailyGoal = dailyGoal,
            goalReached = goalReached,
            updateFlutterPrefs = !isFlutterAlive
        )
        if (isFlutterAlive) {
            notifyFlutterSync()
        }
    }

    fun notifyFlutterSync() {
        mainHandler.post {
            val ch = activeWidgetChannel ?: return@post
            try {
                ch.invokeMethod("onStepTrackerSync", null)
            } catch (_: Exception) {
            }
        }
    }

    fun sendLinkBroadcast(context: Context, connected: Boolean) {
        val linkIntent = Intent(ACTION_ATOMIC_HABITS_LINK).apply {
            setPackage(STEP_TRACKER_PACKAGE)
            putExtra("connected", connected)
            addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
        }
        try {
            context.sendBroadcast(linkIntent)
        } catch (_: Exception) {
        }
    }

    fun isLocallyConnected(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_CONNECTED, false)
    }

    fun saveIncomingIntent(
        context: Context,
        intent: Intent,
        forceConnected: Boolean? = null
    ) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val extras = intent.extras

        val todayStr = todayDateStr()
        val incomingDate = intent.getStringExtra("date")?.takeIf { it.isNotBlank() }
        val existingDate = prefs.getString(KEY_DATE, null)?.takeIf { it.isNotBlank() } ?: todayStr
        val date = incomingDate
            ?: if (extras?.containsKey("today_steps") == true) todayStr else existingDate

        val resetOldDaySteps = date != existingDate
        val existingSteps = if (resetOldDaySteps) {
            0
        } else {
            prefs.getInt(KEY_TODAY_STEPS, 0).coerceAtLeast(0)
        }
        val todaySteps = readNumberExtra(extras?.get("today_steps"), existingSteps)
            .coerceAtLeast(0)

        val existingGoal = prefs.getInt(KEY_DAILY_GOAL, 10000).let {
            if (it > 0) it else 10000
        }
        val dailyGoal = readNumberExtra(extras?.get("daily_goal"), existingGoal).let {
            if (it > 0) it else 10000
        }

        val hasConnectedExtra = extras?.containsKey("connected") == true
        val connected = forceConnected ?: if (hasConnectedExtra) {
            readBooleanExtra(extras?.get("connected"), prefs.getBoolean(KEY_CONNECTED, false))
        } else {
            prefs.getBoolean(KEY_CONNECTED, false)
        }

        val defaultGoalReached = if (extras?.containsKey("today_steps") == true ||
            extras?.containsKey("daily_goal") == true
        ) {
            dailyGoal > 0 && todaySteps >= dailyGoal
        } else {
            prefs.getBoolean(KEY_GOAL_REACHED, false)
        }
        val goalReached = if (extras?.containsKey("goal_reached") == true) {
            readBooleanExtra(extras?.get("goal_reached"), defaultGoalReached)
        } else {
            defaultGoalReached
        } || (dailyGoal > 0 && todaySteps >= dailyGoal)

        val editor = prefs.edit()
            .putString(KEY_DATE, date)
            .putInt(KEY_TODAY_STEPS, todaySteps)
            .putInt(KEY_DAILY_GOAL, dailyGoal)
            .putBoolean(KEY_GOAL_REACHED, goalReached)
            .putBoolean(KEY_CONNECTED, connected)
            .putLong(KEY_UPDATED_AT, System.currentTimeMillis())

        if (forceConnected != null) {
            editor
                .putBoolean(KEY_AWAITING_PROVIDER_SYNC, true)
                .putBoolean(KEY_PENDING_CONNECTED, forceConnected)
        } else if (hasConnectedExtra) {
            editor.putBoolean(KEY_AWAITING_PROVIDER_SYNC, false)
        }
        editor.apply()
    }

    fun setConnectedFromLocal(context: Context, connected: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(KEY_CONNECTED, connected)
            .putBoolean(KEY_AWAITING_PROVIDER_SYNC, true)
            .putBoolean(KEY_PENDING_CONNECTED, connected)
            .putLong(KEY_UPDATED_AT, System.currentTimeMillis())
            .apply()
    }

    fun queryStepTrackerData(context: Context, isInstalled: Boolean): Map<String, Any> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val fallbackDate = prefs.getString(KEY_DATE, null)?.takeIf { it.isNotBlank() }
            ?: todayDateStr()
        val fallbackSteps = prefs.getInt(KEY_TODAY_STEPS, 0).coerceAtLeast(0)
        val fallbackGoal = prefs.getInt(KEY_DAILY_GOAL, 10000).let {
            if (it > 0) it else 10000
        }
        val fallbackGoalReached = prefs.getBoolean(KEY_GOAL_REACHED, false)
        val fallbackConnected = if (isInstalled) prefs.getBoolean(KEY_CONNECTED, false) else false

        if (!isInstalled) {
            return mapOf(
                "installed" to false,
                "connected" to false,
                "date" to fallbackDate,
                "todaySteps" to fallbackSteps,
                "dailyGoal" to fallbackGoal,
                "goalReached" to fallbackGoalReached
            )
        }

        try {
            context.contentResolver.query(PROVIDER_URI, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val date = readCursorString(cursor, "date", fallbackDate)
                        .ifBlank { fallbackDate }
                    val todaySteps = readCursorInt(cursor, "today_steps", fallbackSteps)
                        .coerceAtLeast(0)
                    val dailyGoal = readCursorInt(cursor, "daily_goal", fallbackGoal).let {
                        if (it > 0) it else 10000
                    }
                    val rawGoalReached = readCursorBoolean(
                        cursor,
                        "goal_reached",
                        dailyGoal > 0 && todaySteps >= dailyGoal
                    )
                    val goalReached = rawGoalReached || (dailyGoal > 0 && todaySteps >= dailyGoal)
                    val providerConnected = readCursorBoolean(cursor, "connected", false)
                    val effectiveConnected = resolveEffectiveConnected(
                        context = context,
                        prefs = prefs,
                        providerConnected = providerConnected
                    )

                    prefs.edit()
                        .putString(KEY_DATE, date)
                        .putInt(KEY_TODAY_STEPS, todaySteps)
                        .putInt(KEY_DAILY_GOAL, dailyGoal)
                        .putBoolean(KEY_GOAL_REACHED, goalReached)
                        .putBoolean(KEY_CONNECTED, effectiveConnected)
                        .putLong(KEY_UPDATED_AT, System.currentTimeMillis())
                        .apply()

                    return mapOf(
                        "installed" to true,
                        "connected" to effectiveConnected,
                        "date" to date,
                        "todaySteps" to todaySteps,
                        "dailyGoal" to dailyGoal,
                        "goalReached" to goalReached
                    )
                }
            }
        } catch (_: Exception) {
            // Fall back to locally cached bridge preferences when provider is unavailable.
        }

        return mapOf(
            "installed" to true,
            "connected" to fallbackConnected,
            "date" to fallbackDate,
            "todaySteps" to fallbackSteps,
            "dailyGoal" to fallbackGoal,
            "goalReached" to fallbackGoalReached
        )
    }

    private fun resolveEffectiveConnected(
        context: Context,
        prefs: SharedPreferences,
        providerConnected: Boolean
    ): Boolean {
        val awaiting = prefs.getBoolean(KEY_AWAITING_PROVIDER_SYNC, false)
        if (!awaiting) return providerConnected

        val pendingVal = prefs.getBoolean(KEY_PENDING_CONNECTED, providerConnected)
        if (providerConnected == pendingVal) {
            prefs.edit().putBoolean(KEY_AWAITING_PROVIDER_SYNC, false).apply()
            return providerConnected
        }
        // Keep the user's explicit local link state if Steper missed or has not yet
        // processed the background link broadcast, and re-broadcast it cleanly.
        sendLinkBroadcast(context, pendingVal)
        return pendingVal
    }

    private fun readNumberExtra(raw: Any?, fallback: Int): Int {
        return when (raw) {
            is Number -> raw.toInt()
            is String -> raw.trim().toIntOrNull() ?: fallback
            else -> fallback
        }
    }

    private fun readBooleanExtra(raw: Any?, fallback: Boolean): Boolean {
        return when (raw) {
            is Boolean -> raw
            is Number -> raw.toInt() != 0
            is String -> {
                val lower = raw.trim().lowercase(Locale.US)
                when (lower) {
                    "true", "1", "yes" -> true
                    "false", "0", "no" -> false
                    else -> fallback
                }
            }
            else -> fallback
        }
    }

    private fun readCursorString(cursor: Cursor, colName: String, fallback: String): String {
        val idx = cursor.getColumnIndex(colName)
        if (idx < 0 || cursor.isNull(idx)) return fallback
        return cursor.getString(idx) ?: fallback
    }

    private fun readCursorInt(cursor: Cursor, colName: String, fallback: Int): Int {
        val idx = cursor.getColumnIndex(colName)
        if (idx < 0 || cursor.isNull(idx)) return fallback
        return when (cursor.getType(idx)) {
            Cursor.FIELD_TYPE_INTEGER -> cursor.getInt(idx)
            Cursor.FIELD_TYPE_FLOAT -> cursor.getDouble(idx).toInt()
            Cursor.FIELD_TYPE_STRING -> cursor.getString(idx)?.trim()?.toIntOrNull() ?: fallback
            else -> fallback
        }
    }

    private fun readCursorBoolean(cursor: Cursor, colName: String, fallback: Boolean): Boolean {
        val idx = cursor.getColumnIndex(colName)
        if (idx < 0 || cursor.isNull(idx)) return fallback
        return when (cursor.getType(idx)) {
            Cursor.FIELD_TYPE_INTEGER -> cursor.getInt(idx) != 0
            Cursor.FIELD_TYPE_FLOAT -> cursor.getDouble(idx) != 0.0
            Cursor.FIELD_TYPE_STRING -> {
                val lower = cursor.getString(idx)?.trim()?.lowercase(Locale.US)
                when (lower) {
                    "true", "1", "yes" -> true
                    "false", "0", "no" -> false
                    else -> fallback
                }
            }
            else -> fallback
        }
    }

    private fun todayDateStr(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
}
