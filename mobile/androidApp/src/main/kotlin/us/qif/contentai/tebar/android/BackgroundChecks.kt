package us.qif.contentai.tebar.android

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.ktor.client.engine.okhttp.OkHttp
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import us.qif.contentai.tebar.data.BackgroundCheck
import us.qif.contentai.tebar.data.BackgroundNews
import us.qif.contentai.tebar.data.TebarApi
import us.qif.contentai.tebar.data.isSameSignIn
import us.qif.contentai.tebar.data.isSignInCredential
import us.qif.contentai.tebar.ui.BackgroundControl

private const val WORK = "background-check"
private const val CHANNEL = "activity"
private const val PREFERENCES = "tebar_background"
private const val ENABLED = "enabled"
private const val COMMENTS_NOTIFICATION = 1
private const val POSTS_NOTIFICATION = 2

class AndroidBackgroundControl(private val app: TebarApplication) : BackgroundControl {
    private val preferences = app.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    override fun isEnabled() = preferences.getBoolean(ENABLED, false)

    override fun setEnabled(enabled: Boolean) {
        preferences.edit().putBoolean(ENABLED, enabled).apply()
        val work = WorkManager.getInstance(app)
        if (enabled) {
            // 15 minutes is the shortest period Android allows, and it may run later.
            val request = PeriodicWorkRequestBuilder<BackgroundCheckWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            work.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
        } else {
            work.cancelUniqueWork(WORK)
            app.getSystemService(NotificationManager::class.java).cancelAll()
        }
    }
}

class BackgroundCheckWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val app = applicationContext as TebarApplication
        val key = app.credentials.read()
        if (key == null || !isSignInCredential(key)) return Result.success()
        val api = TebarApi(key, BuildConfig.API_BASE_URL, OkHttp.create(), app.credentials)
        return try {
            val news = BackgroundCheck(api, app.store).run()
            // Signed out while the check ran: show nothing from that account.
            if (isSameSignIn(key, app.credentials.read())) notify(app, news)
            Result.success()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // The next period tries again.
            Result.success()
        } finally {
            api.close()
        }
    }

    private fun notify(context: Context, news: BackgroundNews) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled()) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.channel_activity), NotificationManager.IMPORTANCE_DEFAULT),
        )
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        // Only counts are shown: comment text never appears on the lock screen.
        fun show(id: Int, text: String) = manager.notify(
            id,
            android.app.Notification.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentTitle(text)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
        val resources = context.resources
        if (news.newComments > 0) {
            show(COMMENTS_NOTIFICATION, resources.getQuantityString(R.plurals.new_comments, news.newComments, news.newComments))
        }
        if (news.failedPosts > 0) {
            show(POSTS_NOTIFICATION, resources.getQuantityString(R.plurals.failed_posts, news.failedPosts, news.failedPosts))
        }
    }
}
