package io.github.aedev.flow.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import dagger.hilt.android.EntryPointAccessors
import io.github.aedev.flow.data.video.downloader.work.DownloadActionReceiver
import io.github.aedev.flow.data.video.downloader.work.DownloadController
import kotlinx.coroutines.Job

/**
 * BroadcastReceiver for handling notification action clicks
 */
class NotificationActionReceiver : BroadcastReceiver() {
    
    companion object {
        const val ACTION_CANCEL_DOWNLOAD = "io.github.aedev.flow.action.CANCEL_DOWNLOAD"
        const val ACTION_RETRY_DOWNLOAD = "io.github.aedev.flow.action.RETRY_DOWNLOAD"
        const val ACTION_PAUSE_DOWNLOAD = "io.github.aedev.flow.action.PAUSE_DOWNLOAD"
        const val ACTION_RESUME_DOWNLOAD = "io.github.aedev.flow.action.RESUME_DOWNLOAD"
        const val ACTION_DISMISS_NOTIFICATION = "io.github.aedev.flow.action.DISMISS_NOTIFICATION"
        
        const val EXTRA_NOTIFICATION_ID = "notification_id"
        const val EXTRA_VIDEO_ID = "video_id"
        const val EXTRA_VIDEO_TITLE = "video_title"
        const val EXTRA_DOWNLOAD_ID = "download_id"
    }
    
    override fun onReceive(context: Context, intent: Intent) {
        Log.d("NotificationAction", "Received action: ${intent.action}")
        
        when (intent.action) {
            ACTION_CANCEL_DOWNLOAD -> handleCancelDownload(context, intent)
            ACTION_RETRY_DOWNLOAD -> handleRetryDownload(context, intent)
            ACTION_PAUSE_DOWNLOAD -> handlePauseDownload(context, intent)
            ACTION_RESUME_DOWNLOAD -> handleResumeDownload(context, intent)
            ACTION_DISMISS_NOTIFICATION -> handleDismissNotification(context, intent)
        }
    }
    
    private fun handleCancelDownload(context: Context, intent: Intent) {
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
        val downloadId = intent.getLongExtra(EXTRA_DOWNLOAD_ID, -1)
        
        // Cancel the notification
        if (notificationId != -1) {
            NotificationHelper.cancelNotification(context, notificationId)
        }
        
        // Cancel the actual download task in system DownloadManager
        if (downloadId != -1L) {
            val downloadManager = context.getSystemService(Context.DOWNLOAD_SERVICE) as android.app.DownloadManager
            downloadManager.remove(downloadId)
            Log.d("NotificationAction", "Download cancelled in system DownloadManager: $downloadId")
        }
    }
    
    private fun handleRetryDownload(context: Context, intent: Intent) {
        val videoId = intent.getStringExtra(EXTRA_VIDEO_ID)
        val videoTitle = intent.getStringExtra(EXTRA_VIDEO_TITLE)
        
        Log.d("NotificationAction", "Retrying download for: $videoTitle (ID: $videoId)")
        dispatchToController(context, videoId, "retry") { controller, id -> controller.retry(id) }
    }
    
    private fun handlePauseDownload(context: Context, intent: Intent) {
        val videoId = intent.getStringExtra(EXTRA_VIDEO_ID)
        
        Log.d("NotificationAction", "Pausing download: $videoId")
        dispatchToController(context, videoId, "pause") { controller, id -> controller.pause(id) }
    }
    
    private fun handleResumeDownload(context: Context, intent: Intent) {
        val videoId = intent.getStringExtra(EXTRA_VIDEO_ID)
        
        Log.d("NotificationAction", "Resuming download: $videoId")
        dispatchToController(context, videoId, "resume") { controller, id -> controller.resume(id) }
    }

    /**
     * Hands a retry/pause/resume to the app's [DownloadController], the same way
     * [DownloadActionReceiver] does. The controller is keyed by video id, so an intent without one
     * is ignored. goAsync keeps the process alive until the controller's database write is done.
     */
    private fun dispatchToController(
        context: Context,
        videoId: String?,
        action: String,
        block: (DownloadController, String) -> Job,
    ) {
        if (videoId.isNullOrBlank()) {
            Log.w("NotificationAction", "Ignoring $action: no $EXTRA_VIDEO_ID extra")
            return
        }
        val pending = goAsync()
        try {
            val controller =
                EntryPointAccessors
                    .fromApplication(context.applicationContext, DownloadActionReceiver.Dependencies::class.java)
                    .downloadController()
            block(controller, videoId).invokeOnCompletion { pending?.finish() }
        } catch (e: Exception) {
            Log.e("NotificationAction", "Could not $action download $videoId", e)
            pending?.finish()
        }
    }
    
    private fun handleDismissNotification(context: Context, intent: Intent) {
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
        
        if (notificationId != -1) {
            NotificationHelper.cancelNotification(context, notificationId)
        }
    }
}
