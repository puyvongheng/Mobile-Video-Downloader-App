package com.koy.videodownloader.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.koy.videodownloader.KoyApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class DownloadActionReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_PAUSE = "com.koy.videodownloader.ACTION_PAUSE"
        const val ACTION_RESUME = "com.koy.videodownloader.ACTION_RESUME"
        const val ACTION_CANCEL = "com.koy.videodownloader.ACTION_CANCEL"
        const val ACTION_RETRY = "com.koy.videodownloader.ACTION_RETRY"
        const val EXTRA_TASK_ID = "extra_task_id"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val taskId = intent.getStringExtra(EXTRA_TASK_ID) ?: return
        val app = context.applicationContext as? KoyApplication ?: return
        val coordinator = app.container.downloadCoordinator
        val pendingResult = goAsync()

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    ACTION_PAUSE -> coordinator.pauseTask(taskId)
                    ACTION_RESUME -> coordinator.resumeTask(taskId)
                    ACTION_CANCEL -> coordinator.cancelTask(taskId)
                    ACTION_RETRY -> coordinator.retryTask(taskId)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
