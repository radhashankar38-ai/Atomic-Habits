package com.atomichabits.atomic_habits

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

class MainActivity : FlutterActivity() {
    companion object {
        private const val WIDGET_CHANNEL = "com.atomichabits.atomic_habits/widget"
        private const val REQ_POST_NOTIFICATIONS = 4091
    }

    private var widgetChannel: MethodChannel? = null
    private var pendingOpenTab: String? = null
    private var pendingEditTodoId: String? = null
    private var pendingPermissionResult: MethodChannel.Result? = null
    private var stepContentObserver: ContentObserver? = null
    private var isStepObserverRegistered = false

    private val stepSyncReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != StepSyncBridge.ACTION_SYNC_STEPS) return
            val appCtx = applicationContext
            StepSyncBridge.saveIncomingIntent(appCtx, intent)
            StepSyncBridge.syncBackgroundAndNotify(appCtx)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        extractOpenArgs(intent)
        handleConnectAppIntent(intent)
        NotificationScheduler.ensureChannels(applicationContext)
        registerStepSyncBridge()
    }

    override fun onResume() {
        super.onResume()
        ensureStepContentObserver()
        NotificationScheduler.rescheduleAll(applicationContext)
    }

    override fun onDestroy() {
        if (StepSyncBridge.activeWidgetChannel == widgetChannel) {
            StepSyncBridge.activeWidgetChannel = null
        }
        StepSyncBridge.isDynamicReceiverActive = false
        try {
            unregisterReceiver(stepSyncReceiver)
        } catch (_: Exception) {
        }
        stepContentObserver?.let { observer ->
            try {
                contentResolver.unregisterContentObserver(observer)
            } catch (_: Exception) {
            }
        }
        isStepObserverRegistered = false
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleConnectAppIntent(intent)
        val tab = intent.getStringExtra(WidgetStore.EXTRA_OPEN_TAB)
        val editTodoId = intent.getStringExtra(WidgetStore.EXTRA_EDIT_TODO_ID)
        if (tab.isNullOrEmpty() && editTodoId.isNullOrEmpty()) return

        val ch = widgetChannel
        if (ch != null) {
            ch.invokeMethod(
                "openTab",
                mapOf(
                    "tab" to (tab ?: "todo"),
                    "editTodoId" to editTodoId
                )
            )
        } else {
            if (!tab.isNullOrEmpty()) pendingOpenTab = tab
            if (!editTodoId.isNullOrEmpty()) pendingEditTodoId = editTodoId
        }
    }

    private fun handleConnectAppIntent(intent: Intent?) {
        if (intent?.getStringExtra("connect_app") != "steps_tracker") return
        StepSyncBridge.saveIncomingIntent(
            applicationContext,
            intent,
            forceConnected = true
        )
        StepSyncBridge.syncBackgroundAndNotify(applicationContext)
    }

    private fun registerStepSyncBridge() {
        val filter = IntentFilter(StepSyncBridge.ACTION_SYNC_STEPS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(stepSyncReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(stepSyncReceiver, filter)
        }
        StepSyncBridge.isDynamicReceiverActive = true
        ensureStepContentObserver()
    }

    private fun ensureStepContentObserver() {
        if (isStepObserverRegistered) return
        try {
            if (!isPackageInstalled(StepSyncBridge.STEP_TRACKER_PACKAGE)) return
            val observer = stepContentObserver
                ?: object : ContentObserver(Handler(Looper.getMainLooper())) {
                    override fun onChange(selfChange: Boolean) {
                        super.onChange(selfChange)
                        StepSyncBridge.notifyFlutterSync()
                    }

                    override fun onChange(selfChange: Boolean, uri: Uri?) {
                        super.onChange(selfChange, uri)
                        StepSyncBridge.notifyFlutterSync()
                    }
                }.also { stepContentObserver = it }
            contentResolver.registerContentObserver(
                StepSyncBridge.PROVIDER_URI,
                true,
                observer
            )
            isStepObserverRegistered = true
        } catch (_: Exception) {
            isStepObserverRegistered = false
        }
    }

    private fun isPackageInstalled(packageName: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, 0)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun extractOpenArgs(intent: Intent?) {
        val tab = intent?.getStringExtra(WidgetStore.EXTRA_OPEN_TAB)
        val editTodoId = intent?.getStringExtra(WidgetStore.EXTRA_EDIT_TODO_ID)
        if (!tab.isNullOrEmpty()) {
            pendingOpenTab = tab
        }
        if (!editTodoId.isNullOrEmpty()) {
            pendingEditTodoId = editTodoId
            if (pendingOpenTab.isNullOrEmpty()) {
                pendingOpenTab = "todo"
            }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_POST_NOTIFICATIONS) {
            val granted = grantResults.isNotEmpty() &&
                grantResults[0] == PackageManager.PERMISSION_GRANTED
            pendingPermissionResult?.success(granted)
            pendingPermissionResult = null
            if (granted) {
                NotificationScheduler.rescheduleAll(applicationContext)
            }
        }
    }

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        val channel = MethodChannel(flutterEngine.dartExecutor.binaryMessenger, WIDGET_CHANNEL)
        widgetChannel = channel
        StepSyncBridge.activeWidgetChannel = channel
        channel.setMethodCallHandler { call, result ->
            when (call.method) {
                "updateWidgets" -> {
                    val payload = call.argument<String>("payload") ?: "{}"
                    WidgetStore.saveAllPayloads(applicationContext, payload)
                    WidgetStore.updateAllWidgets(applicationContext)
                    NotificationScheduler.rescheduleAll(applicationContext)
                    result.success(true)
                }

                "updateWidget" -> {
                    val payload = call.argument<String>("payload") ?: "[]"
                    WidgetStore.saveLegacyRingsPayload(applicationContext, payload)
                    HabitRingsWidgetProvider.updateAllWidgets(applicationContext)
                    result.success(true)
                }

                "consumePendingLaunch" -> {
                    val tab = pendingOpenTab
                    val editTodoId = pendingEditTodoId
                    pendingOpenTab = null
                    pendingEditTodoId = null
                    if (tab == null && editTodoId == null) {
                        result.success(null)
                    } else {
                        result.success(
                            mapOf(
                                "tab" to tab,
                                "editTodoId" to editTodoId
                            )
                        )
                    }
                }

                "consumePendingTab" -> {
                    val tab = pendingOpenTab
                    pendingOpenTab = null
                    pendingEditTodoId = null
                    result.success(tab)
                }

                "requestNotificationPermission" -> {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                        val granted = NotificationReceiver.canPostNotifications(applicationContext)
                        if (granted) NotificationScheduler.rescheduleAll(applicationContext)
                        result.success(granted)
                    } else if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                        PackageManager.PERMISSION_GRANTED
                    ) {
                        val granted = NotificationReceiver.canPostNotifications(applicationContext)
                        if (granted) NotificationScheduler.rescheduleAll(applicationContext)
                        result.success(granted)
                    } else {
                        pendingPermissionResult?.success(false)
                        pendingPermissionResult = result
                        requestPermissions(
                            arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                            REQ_POST_NOTIFICATIONS
                        )
                    }
                }

                "openNotificationSettings" -> {
                    val ok = try {
                        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                            }
                        } else {
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", packageName, null)
                            )
                        }
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        startActivity(intent)
                        true
                    } catch (_: Exception) {
                        false
                    }
                    result.success(ok)
                }

                "testNotification" -> {
                    val kind = call.argument<String>("kind") ?: "habits"
                    val permitted = NotificationReceiver.canPostNotifications(applicationContext)
                    if (!permitted) {
                        result.success(false)
                    } else {
                        val sent = NotificationReceiver.sendTestNotifications(
                            applicationContext,
                            kind
                        )
                        result.success(sent)
                    }
                }

                "isAppInstalled" -> {
                    val packageName = call.argument<String>("packageName")
                    result.success(!packageName.isNullOrBlank() && isPackageInstalled(packageName))
                }

                "queryStepTrackerData" -> {
                    val installed = isPackageInstalled(StepSyncBridge.STEP_TRACKER_PACKAGE)
                    if (installed) {
                        ensureStepContentObserver()
                    }
                    result.success(
                        StepSyncBridge.queryStepTrackerData(applicationContext, installed)
                    )
                }

                "setStepTrackerConnected" -> {
                    val connected = call.argument<Boolean>("connected") ?: false
                    StepSyncBridge.setConnectedFromLocal(applicationContext, connected)
                    StepSyncBridge.sendLinkBroadcast(applicationContext, connected)
                    result.success(true)
                }

                "openExternalUrl" -> {
                    val url = call.argument<String>("url")
                    if (url.isNullOrBlank()) {
                        result.success(false)
                    } else {
                        val ok = try {
                            val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            startActivity(viewIntent)
                            true
                        } catch (_: Exception) {
                            false
                        }
                        result.success(ok)
                    }
                }

                "openApp" -> {
                    val packageName = call.argument<String>("packageName")
                    if (packageName.isNullOrBlank()) {
                        result.success(false)
                    } else {
                        val ok = try {
                            if (packageName == StepSyncBridge.STEP_TRACKER_PACKAGE) {
                                StepSyncBridge.sendLinkBroadcast(
                                    applicationContext,
                                    StepSyncBridge.isLocallyConnected(applicationContext)
                                )
                            }
                            val launchIntent =
                                packageManager.getLaunchIntentForPackage(packageName)?.apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                            if (launchIntent != null) {
                                startActivity(launchIntent)
                                true
                            } else {
                                false
                            }
                        } catch (_: Exception) {
                            false
                        }
                        result.success(ok)
                    }
                }

                else -> result.notImplemented()
            }
        }
    }
}
