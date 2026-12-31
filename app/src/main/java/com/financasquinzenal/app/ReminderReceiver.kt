package com.financasquinzenal.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.UserManager
import com.financasquinzenal.app.data.store.FinanceStore
import com.financasquinzenal.app.notifications.ReminderScheduler
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action
        val shouldReschedule = action == Intent.ACTION_BOOT_COMPLETED ||
                action == Intent.ACTION_MY_PACKAGE_REPLACED ||
                action == Intent.ACTION_TIME_CHANGED ||
                action == Intent.ACTION_TIMEZONE_CHANGED ||
                action == "android.intent.action.QUICKBOOT_POWERON"

        val appCtx = context.applicationContext
        val pendingResult = goAsync()
        Thread({
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    val um = appCtx.getSystemService(Context.USER_SERVICE) as? UserManager
                    if (um != null && !um.isUserUnlocked) return@Thread
                }

                val store = FinanceStore.getInstance(appCtx)
                if (store.state.value.isLoading) {
                    val loaded = runBlocking {
                        withTimeoutOrNull(3_500L) {
                            store.state.first { !it.isLoading }
                        }
                    } != null
                    if (!loaded) return@Thread
                }

                if (shouldReschedule) {
                    val currentState = store.state.value
                    ReminderScheduler.scheduleDailyInternal(
                        appCtx = appCtx,
                        settings = currentState.settings,
                        forceReschedule = true,
                        cardsSignature = ReminderScheduler.buildCardScheduleSignature(currentState)
                    )
                }

                ReminderScheduler.sendNotificationIfNeeded(
                    context = appCtx,
                    isTest = false,
                    maxLoadWaitMs = 500L
                )
            } finally {
                runCatching { pendingResult.finish() }
            }
        }, "norte-reminder-receiver").start()
    }
}
