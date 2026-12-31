package app.customgram

import app.customgram.ui.tr
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import app.customgram.core.Tg
import app.customgram.ui.Style
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Style.load(this); app.customgram.ui.Words.load(this); app.customgram.core.Play.init(this); Notify.channels(this)
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = Tg.setForeground(true)
            override fun onStop(owner: LifecycleOwner) = Tg.setForeground(false)
        })
        if (BuildConfig.DEMO) Class.forName("app.customgram.Demo").getMethod("start", Context::class.java).invoke(null, this) else if (Build.FINGERPRINT != "robolectric") Tg.start(this)
    }
    companion object {
        val VERSION: String = BuildConfig.VERSION_NAME
        fun background(c: Context) = c.getSharedPreferences("app", MODE_PRIVATE).getBoolean("bg", true)
        fun setBackground(c: Context, on: Boolean) { c.getSharedPreferences("app", MODE_PRIVATE).edit().putBoolean("bg", on).apply(); syncService(c) }
        /** Constant connection. Android allows it only together with a permanent notification, so it is off unless asked for. */
        fun hold(c: Context) = c.getSharedPreferences("app", MODE_PRIVATE).getBoolean("hold", false)
        fun setHold(c: Context, on: Boolean) { c.getSharedPreferences("app", MODE_PRIVATE).edit().putBoolean("hold", on).apply(); syncService(c) }
        /** Without a push service messages in the background come either from short regular checks or from a constant connection. */
        fun syncService(c: Context) {
            val i = Intent(c, LinkService::class.java); val hold = background(c) && hold(c)
            if (!hold) runCatching { c.stopService(i); Notify.dropLink(c) }
            if (!background(c) || hold) Check.off(c)
            if (background(c) && Tg.auth.value == app.customgram.core.Auth.Ready) runCatching { if (hold) { Notify.link(c); ContextCompat.startForegroundService(c, i) } else Check.on(c) }
        }
    }
}

/** Short look for new messages while the app is closed: an alarm that also works in a sleeping phone, and a job that restores the alarm after a restart. Nothing is shown in the shade. */
object Check {
    private const val EVERY = 6 * 60_000L
    private fun alarm(c: Context) = PendingIntent.getBroadcast(c, 7, Intent(c, CheckReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    fun on(c: Context) { next(c); val j = c.getSystemService(android.app.job.JobScheduler::class.java); if (j.getPendingJob(7) == null) j.schedule(android.app.job.JobInfo.Builder(7, ComponentName(c, CheckJob::class.java)).setPeriodic(15 * 60_000L).setRequiredNetworkType(android.app.job.JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build()) }
    fun off(c: Context) { runCatching { c.getSystemService(AlarmManager::class.java).cancel(alarm(c)); c.getSystemService(android.app.job.JobScheduler::class.java).cancel(7) } }
    fun next(c: Context) { runCatching { c.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, android.os.SystemClock.elapsedRealtime() + EVERY, alarm(c)) } }
    /** Wakes the connection, waits until everything missed has arrived and calls [done]. */
    @OptIn(DelicateCoroutinesApi::class) fun run(c: Context, done: () -> Unit) { if (!App.background(c) || App.hold(c)) { done(); return }
        GlobalScope.launch(Dispatchers.Default) { try { if (withTimeoutOrNull(12_000) { Tg.auth.first { it == app.customgram.core.Auth.Ready } } != null) { next(c); if (!Tg.foreground) { Tg.wake(); delay(1200); withTimeoutOrNull(12_000) { Tg.conn.first { it == app.customgram.core.Conn.Ready } }; delay(2500) } } } finally { done() } } }
}
class CheckReceiver : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { val p = goAsync(); Check.run(c.applicationContext) { p.finish() } } }
class CheckJob : android.app.job.JobService() {
    override fun onStartJob(p: android.app.job.JobParameters): Boolean { Check.run(applicationContext) { jobFinished(p, false) }; return true }
    override fun onStopJob(p: android.app.job.JobParameters) = false
}

class LinkService : Service() {
    override fun onBind(i: Intent?): IBinder? = null
    /** The channel can only go once the service has fully stopped. */
    override fun onDestroy() { val c = applicationContext; android.os.Handler(c.mainLooper).postDelayed({ if (!App.hold(c)) runCatching { Notify.dropLink(c) } }, 1500) }
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        if (!App.hold(this)) { stopSelf(); return START_NOT_STICKY }
        val n = NotificationCompat.Builder(this, "link").setSmallIcon(R.drawable.ic_stat).setContentTitle(tr("Customgram на связи")).setOngoing(true).setSilent(true)
            .setContentIntent(Notify.openIntent(this, 0)).build()
        runCatching { ServiceCompat.startForeground(this, 1, n, if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0) }.onFailure { stopSelf() }
        return START_STICKY
    }
}

/** Starting the process is enough: App.onCreate connects and the service follows once signed in. */
class BootReceiver : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { if (App.background(c)) goAsync().let { p -> android.os.Handler(c.mainLooper).postDelayed({ App.syncService(c); p.finish() }, 6000) } } }

class ReplyReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val chat = i.getLongExtra("chat", 0); val t = RemoteInput.getResultsFromIntent(i)?.getCharSequence("text")?.toString().orEmpty()
        if (chat != 0L && t.isNotBlank()) { Tg.sendText(chat, t); Tg.markRead(chat); Notify.cancel(c, chat) }
    }
}

object Notify {
    private val threads = HashMap<Long, NotificationCompat.MessagingStyle>()
    fun channels(c: Context) {
        val m = c.getSystemService(NotificationManager::class.java)
        m.createNotificationChannel(NotificationChannel("msg", tr("Сообщения"), NotificationManager.IMPORTANCE_HIGH))
    }
    fun link(c: Context) = c.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("link", tr("Связь в фоне"), NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) })
    fun dropLink(c: Context) = c.getSystemService(NotificationManager::class.java).deleteNotificationChannel("link")
    fun openIntent(c: Context, chat: Long): PendingIntent = PendingIntent.getActivity(c, chat.hashCode(), Intent(c, MainActivity::class.java).setAction("chat${chat}").putExtra("chat", chat).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    @Synchronized fun message(c: Context, chat: Long, title: String, from: String?, text: String) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(c, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val s = threads.getOrPut(chat) { NotificationCompat.MessagingStyle(Person.Builder().setName(tr("Ты")).build()) }
        s.isGroupConversation = from != null; s.conversationTitle = if (from != null) title else null
        s.addMessage(text, System.currentTimeMillis(), Person.Builder().setName((from ?: title).ifBlank { "Customgram" }).build())
        val reply = NotificationCompat.Action.Builder(R.drawable.ic_stat, tr("Ответить"), PendingIntent.getBroadcast(c, chat.hashCode(), Intent(c, ReplyReceiver::class.java).putExtra("chat", chat), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE))
            .addRemoteInput(RemoteInput.Builder("text").setLabel(tr("Сообщение")).build()).build()
        NotificationManagerCompat.from(c).notify(chat.toString(), 2, NotificationCompat.Builder(c, "msg").setSmallIcon(R.drawable.ic_stat).setStyle(s).setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE).setPriority(NotificationCompat.PRIORITY_HIGH).setColor(0xFF8D1A29.toInt()).setContentIntent(openIntent(c, chat)).addAction(reply).build())
    }
    @Synchronized fun cancel(c: Context, chat: Long) { if (threads.remove(chat) != null) NotificationManagerCompat.from(c).cancel(chat.toString(), 2) }
}
