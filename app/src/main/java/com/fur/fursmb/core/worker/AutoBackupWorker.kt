package com.fur.fursmb.core.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.BatteryManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.fur.fursmb.core.backup.IncrementalBackupEngine
import com.fur.fursmb.data.local.PreferenceManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

class AutoBackupWorker(
    private val context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    companion object {
        const val WORK_NAME = "fursmb_auto_backup_work"
        private const val CHANNEL_ID = "fursmb_backup_channel"
        private const val NOTIFICATION_ID = 2001
        private const val TAG = "AutoBackupWorker"
    }

    override suspend fun doWork(): Result {
        val prefManager = PreferenceManager.getInstance(context)
        val autoConfig = prefManager.getAutoBackupConfig()

        if (!autoConfig.isEnabled) {
            Log.d(TAG, "Auto backup is disabled, exiting worker")
            return Result.success()
        }

        // Check battery level
        val batteryPct = getBatteryPercentage()
        if (batteryPct < autoConfig.minBatteryPercentage) {
            Log.d(TAG, "Battery level $batteryPct% is lower than required ${autoConfig.minBatteryPercentage}%")
            return Result.retry()
        }

        createNotificationChannel()
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setContentTitle("FurSMB 正在执行后台静默备份")
            .setContentText("正在增量同步所选分类文件到 SMB...")
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                setForeground(
                    ForegroundInfo(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                    )
                )
            } else {
                setForeground(ForegroundInfo(NOTIFICATION_ID, notification))
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to setForeground", e)
        }

        val engine = IncrementalBackupEngine.getInstance()
        engine.startBackup(context, autoConfig.selectedCategories)

        // Wait cleanly for completion event emitted by the backup engine (no startup race condition, no 0-file hang)
        withTimeoutOrNull(3 * 3600 * 1000L) {
            engine.completionEvent.first()
        }

        return Result.success()
    }

    private fun getBatteryPercentage(): Int {
        val ifilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val batteryStatus: Intent? = context.registerReceiver(null, ifilter)
        val level: Int = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale: Int = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        return if (level >= 0 && scale > 0) (level * 100 / scale) else 100
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "FurSMB 备份通知",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "显示后台静默备份任务的进度与状态"
            }
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }
}
