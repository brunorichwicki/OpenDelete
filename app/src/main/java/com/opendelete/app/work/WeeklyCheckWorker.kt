package com.opendelete.app.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.opendelete.app.OpenDeleteApp
import com.opendelete.app.domain.ReminderMath
import com.opendelete.app.domain.model.AppSettings
import com.opendelete.app.ui.MediaAccess
import com.opendelete.app.ui.MediaPermissions
import java.time.DayOfWeek
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/** Conta itens não revisados nas pastas selecionadas e notifica só se houver algum. 100% offline. */
class WeeklyCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (MediaPermissions.access(applicationContext) != MediaAccess.FULL) return Result.success()
        val container = (applicationContext as OpenDeleteApp).container
        val settings = container.settingsStore.current()
        if (settings.selectedBucketIds.isEmpty()) return Result.success()
        val count = container.repository.countPending(settings)
        if (count > 0) Notifications.showNewItems(applicationContext, count)
        return Result.success()
    }
}

object ReminderScheduler {
    private const val WORK_NAME = "weekly_check"

    fun apply(context: Context, settings: AppSettings) {
        val wm = WorkManager.getInstance(context)
        if (!settings.reminderEnabled) {
            wm.cancelUniqueWork(WORK_NAME)
            return
        }
        val delay = ReminderMath.initialDelay(
            ZonedDateTime.now(),
            DayOfWeek.of(settings.reminderDay),
            settings.reminderHour,
            settings.reminderMinute
        )
        val request = PeriodicWorkRequestBuilder<WeeklyCheckWorker>(7, TimeUnit.DAYS)
            .setInitialDelay(delay.toMillis(), TimeUnit.MILLISECONDS)
            .build()
        wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE, request)
    }

    /** Executa a verificação agora (teste manual a partir das Configurações). */
    fun runNow(context: Context) {
        WorkManager.getInstance(context).enqueue(OneTimeWorkRequestBuilder<WeeklyCheckWorker>().build())
    }
}
