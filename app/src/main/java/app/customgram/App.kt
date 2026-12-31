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
        /** Without a push service new messages only arrive while the process lives, so a small foreground service keeps it. */
        fun syncService(c: Context) {
            val i = Intent(c, LinkService::class.java)
            runCatching { if (background(c) && Tg.auth.value == app.customgram.core.Auth.Ready) ContextCompat.startForegroundService(c, i) else c.stopService(i) }
        }
    }
}

class LinkService : Service() {
    override fun onBind(i: Intent?): IBinder? = null
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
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
        m.createNotificationChannel(NotificationChannel("link", tr("Связь в фоне"), NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) })
    }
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
