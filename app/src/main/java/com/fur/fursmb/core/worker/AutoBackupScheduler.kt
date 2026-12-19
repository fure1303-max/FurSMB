package com.fur.fursmb.core.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.fur.fursmb.data.model.AutoBackupConfig
import com.fur.fursmb.data.model.NetworkCondition
import java.util.concurrent.TimeUnit

object AutoBackupScheduler {

    /**
     * Applies the auto backup configuration to WorkManager
     */
    fun updateSchedule(context: Context, config: AutoBackupConfig) {
        val workManager = WorkManager.getInstance(context)

        if (!config.isEnabled) {
            workManager.cancelUniqueWork(AutoBackupWorker.WORK_NAME)
            return
        }

        val requiredNetwork = if (config.networkCondition == NetworkCondition.WIFI_ONLY) {
            NetworkType.UNMETERED
        } else {
            NetworkType.CONNECTED // Allows Cellular and Tailscale VPN
        }

        val constraintsBuilder = Constraints.Builder()
            .setRequiredNetworkType(requiredNetwork)
            .setRequiresCharging(config.onlyWhenCharging)

        if (config.onlyWhenIdle) {
            constraintsBuilder.setRequiresDeviceIdle(true)
        }

        val hours = maxOf(config.intervalHours, 1)
        val periodicRequest = PeriodicWorkRequestBuilder<AutoBackupWorker>(
            hours.toLong(), TimeUnit.HOURS
        )
            .setConstraints(constraintsBuilder.build())
            .build()

        workManager.enqueueUniquePeriodicWork(
            AutoBackupWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            periodicRequest
        )
    }
}
