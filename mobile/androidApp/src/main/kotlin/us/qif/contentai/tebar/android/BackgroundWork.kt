package us.qif.contentai.tebar.android

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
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
import us.qif.contentai.tebar.data.BackgroundCheck
import us.qif.contentai.tebar.data.BackgroundNews
import us.qif.contentai.tebar.data.BackgroundScheduler
import us.qif.contentai.tebar.data.TebarApi
import us.qif.contentai.tebar.data.authFor
import us.qif.contentai.tebar.data.parseTokens

private const val WORK_NAME = "tebar-check"
private const val CHANNEL = "activity"
private const val COMMENTS_ID = 1
private const val FAILED_ID = 2

/** Android runs periodic work at most every 15 minutes and may delay it. */
class WorkScheduler(private val context: Context) : BackgroundScheduler {
    override fun setEnabled(enabled: Boolean) {
        val work = WorkManager.getInstance(context)
        if (enabled) {
            val request = PeriodicWorkRequestBuilder<CheckWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            work.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        } else {
            work.cancelUniqueWork(WORK_NAME)
            context.getSystemService(NotificationManager::class.java).cancelAll()
        }
    }
}

class CheckWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val app = applicationContext as TebarApplication
        val key = app.credentials.read() ?: return Result.success()
        val auth = authFor(key, app.credentials, BuildConfig.API_BASE_URL) { OkHttp.create() }
        val api = TebarApi(auth, BuildConfig.API_BASE_URL, OkHttp.create())
        try {
            // An OAuth secret changes when it is renewed, so only being signed in is checked then.
            notify(
                BackgroundCheck(api, app.store).run {
                    val now = app.credentials.read()
                    now == key || (parseTokens(key) != null && now != null && parseTokens(now) != null)
                },
            )
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // Offline, rate limited or a refused key: the next run tries again, the app reports it.
        } finally {
            api.close()
        }
        return Result.success()
    }

    /** Only counts are shown; comment text never leaves the app. */
    private fun notify(news: BackgroundNews) {
        val context = applicationContext
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                context.getString(R.string.notification_channel),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
        fun show(id: Int, title: Int, text: Int, count: Int) {
            if (count == 0) return
            val open = PendingIntent.getActivity(
                context,
                id,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            manager.notify(
                id,
                android.app.Notification.Builder(context, CHANNEL)
                    .setSmallIcon(android.R.drawable.stat_notify_chat)
                    .setContentTitle(context.getString(title))
                    .setContentText(context.resources.getQuantityString(text, count, count))
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .build(),
            )
        }
        show(COMMENTS_ID, R.string.notification_comments_title, R.plurals.notification_comments, news.newComments)
        show(FAILED_ID, R.string.notification_failed_title, R.plurals.notification_failed, news.newFailedPosts)
    }
}
