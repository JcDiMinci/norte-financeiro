package com.financasquinzenal.app

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.financasquinzenal.app.notifications.ReminderScheduler

class ReminderWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : Worker(appContext, workerParams) {
    override fun doWork(): Result {
        ReminderScheduler.sendNotificationIfNeeded(applicationContext, isTest = false)
        return Result.success()
    }
}
