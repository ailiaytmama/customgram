package app.customgram

import android.content.Context
import app.customgram.core.*
import app.customgram.ui.*
import java.io.File
import kotlinx.coroutines.*

@OptIn(DelicateCoroutinesApi::class)
/** Invented chats for checks on an emulator without an account. Never part of the released app. */
object Demo {
    @JvmStatic fun start(c: Context) {
        val dir = File(c.filesDir, "demo").apply { mkdirs() }; c.assets.list("demo")!!.forEach { n -> File(dir, n).let { f -> if (!f.exists()) c.assets.open("demo/$n").use { i -> f.outputStream().use { i.copyTo(it) } } } }
        fun p(n: String) = File(dir, n).path
        val a = Pic(101, p("a.png"), null, 400, 400); val b = Pic(102, p("b.png"), null, 400, 400); val now = (System.currentTimeMillis() / 1000).toInt(); for ((i, n) in mapOf(101 to "a.png", 102 to "b.png", 103 to "note.mp4", 104 to "voice.ogg", 105 to "song.mp3", 106 to "e.webm", 107 to "p.tgs", 108 to "story.mp4")) Tg.file(i, p(n))
        Tg.emoji(1).value = StickerUi(106, p("e.webm"), "webm", null, "🙂", 100, 100, 1); Tg.emoji(2).value = StickerUi(107, p("p.tgs"), "tgs", null, "🔴", 512, 512, 2)
        val wave = List(28) { ((it * 37) % 23) / 23f }; val song = Song(6, 105, p("song.mp3"), 600_000, Track.Music, "Ночная смена", "Северный порт", 40, a, 1, 6)
        val msgs = listOf(MsgUi(9, 1, false, "Статус и эмодзи 🙂 🔴 в тексте", "21:47", now, spans = listOf(Span(16, 18, "e", "1"), Span(19, 21, "e", "2"))), MsgUi(8, 1, true, "Понял. Возьму кофе", "21:43", now, Sent.Read, reactions = listOf(Triple("👍", 1, false), Triple("c:2", 3, true))),
            MsgUi(7, 1, false, "", "21:42", now, body = Body.Voice(104, p("voice.ogg"), 20, wave, false, null, 90_000)), MsgUi(6, 1, false, "", "21:41", now, body = Body.Audio(song)), MsgUi(5, 1, true, "", "21:40", now, Sent.Read, body = Body.Video(103, p("note.mp4"), 400_000, 9, a, 480, 480, "video.mp4", "video/mp4", note = true)), MsgUi(4, 1, false, "", "21:39", now, body = Body.Sticker(null, "🙂", 106, "webm", 100, 100)), MsgUi(3, 1, false, "Ну что, выбираешься сегодня?", "21:38", now))
        Tg.lists.value = mapOf(0 to listOf(ChatUi(1, "Лёха", "Ну ты где, мы уже на месте", "21:47", 3, online = true, badge = 1, mark = 1, ring = 2), ChatUi(2, "Кирилл", "печатает…", "21:30", 1, typing = true, badge = 2, mark = 1)) + (3L..30L).map { ChatUi(it, "Чат $it", "Сообщение номер $it", "20:$it", kind = if (it % 3 == 0L) Kind.Channel else Kind.Group, pic = if (it % 2 == 0L) a else null) })
        Tg.folders.value = listOf(FolderUi(0, "Все"), FolderUi(1, "Личные"), FolderUi(2, "Группы")); Tg.rings.value = listOf(RingUi(1, "Лёха", a, 2, 2), RingUi(2, "Кирилл", b, 3, 1), RingUi(3, "Ночной город", a, 1, 1)); Tg.me.value = "Тест"; Tg.conn.value = Conn.Ready
        Tg.demo = { id -> OpenUi(id, "Лёха", "в сети", Kind.Person, a, msgs, pinned = msgs.last(), badge = 1, mark = 1, ring = 2) }
        More.sample = { ProfileUi(it, 5, "Лёха Северный", "в сети", Kind.Person, a, a, "+7 900 000-00-00", "leha", "Гараж, дождь и старые пластинки", "https://t.me/leha", false, false, false, false, 1, 1, 2, listOf(0xFF35506B.toInt(), 0xFF1C2C3C.toInt()), 12, true, "4 ноября", song, 2, true) }
        More.demoStories = listOf(StoryUi(1, 1, "21:10", b, null, "Дождь опять на весь вечер", 0, 0, false, false, true, "Все", false, false), StoryUi(1, 2, "21:12", null, Body.Video(108, p("story.mp4"), 900_000, 8, a, 720, 1280, "story.mp4", "video/mp4"), "Видео", 0, 0, false, false, true, "Все", false, false))
        Tg.auth.value = Auth.Ready
        (c as android.app.Application).registerActivityLifecycleCallbacks(object : android.app.Application.ActivityLifecycleCallbacks { override fun onActivityCreated(a: android.app.Activity, b: android.os.Bundle?) { if (a.intent.getBooleanExtra("calm", false)) Style.set { copy(motion = false, glass = false) }; a.intent.getStringExtra("check")?.let { check(c, dir, it) } }
            override fun onActivityStarted(a: android.app.Activity) {}
            override fun onActivityResumed(a: android.app.Activity) {}
            override fun onActivityPaused(a: android.app.Activity) {}
            override fun onActivityStopped(a: android.app.Activity) {}
            override fun onActivitySaveInstanceState(a: android.app.Activity, b: android.os.Bundle) {}
            override fun onActivityDestroyed(a: android.app.Activity) {} })
    }
    private fun say(s: String) { android.util.Log.i("CHECK", s) }
    /** Runs the parts that need real codecs and a camera and writes the outcome to the log. */
    private var ran = false
    private fun check(c: Context, dir: File, what: String) { if (ran) return; ran = true; GlobalScope.launch(Dispatchers.Main) { delay(4000)
        if ("w" in what) withContext(Dispatchers.Default) { runCatching { val (l, ms) = Webm.frames(File(dir, "e.webm"), 72, 24); val b = l[l.size / 2]; b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, File(dir, "webm.png").outputStream()); say("webm ${l.size} frames, $ms ms, ${b.width}x${b.height}, corner alpha ${b.getPixel(1, 1) ushr 24}, centre ${b.getPixel(36, 36) ushr 24}") }.onFailure { say("webm FAILED $it") }
            runCatching { val s = Strips.load(File(dir, "p.tgs").path, "tgs", 72, 24)!!; s.frames[5].compress(android.graphics.Bitmap.CompressFormat.PNG, 100, File(dir, "tgs.png").outputStream()); say("tgs ${s.frames.size} frames, ${s.seconds} s, centre ${Integer.toHexString(s.frames[5].getPixel(36, 36))}") }.onFailure { say("tgs FAILED $it") } }
        if ("p" in what) runCatching { val s = Song(6, 105, File(dir, "song.mp3").path, 600_000, Track.Music, "Ночная смена", "Северный порт", 40); Play.toggle(s); delay(9000); say("play ${Play.now.value?.on} ${Play.now.value?.length} at ${Play.at.floatValue}"); Play.faster(); Play.seek(.5f); delay(4000); say("after seek ${Play.at.floatValue} speed ${Play.now.value?.speed}"); val m = c.getSystemService(android.app.NotificationManager::class.java); say("notifications ${m.activeNotifications.map { it.notification.channelId }}"); Play.pause(true); delay(1500); say("paused ${Play.now.value?.on}"); Play.stop(); delay(1500); say("stopped ${Play.now.value} ${m.activeNotifications.size}") }.onFailure { say("play FAILED $it") }
        if ("t" in what) runCatching { val over = android.graphics.Bitmap.createBitmap(720, 1280, android.graphics.Bitmap.Config.ARGB_8888).also { android.graphics.Canvas(it).drawCircle(360f, 300f, 120f, android.graphics.Paint().apply { color = android.graphics.Color.RED }) }; val f = convert(c, Take(File(dir, "note.mp4"), true, 480, 480, 9f, false), File(dir, "t.mp4"), false, over, tone(Triple(.2f, .3f, -1f), 0f)); say("convert ${f.length()}") }.onFailure { say("convert FAILED $it") }
        suspend fun shot(rig: Rig, w: Int, h: Int, n: String) { var p: android.graphics.Bitmap? = null; val t0 = System.currentTimeMillis(); while (p == null && System.currentTimeMillis() - t0 < 60_000) { p = rig.photo(w, h); if (p == null) delay(1000) }; say("photo $n ${p?.width}x${p?.height} after ${System.currentTimeMillis() - t0}"); p?.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, File(dir, "$n.png").outputStream()) }
        val home = androidx.lifecycle.ProcessLifecycleOwner.get()
        if ("c" in what) runCatching { Eyes.check(c, home) {} }.onFailure { say("camera FAILED $it") }.also { CamLog.text(c).lines().forEach { say(it) } }
        // Everything a person can press while a round message is being recorded.
        if ("f" in what) runCatching { val n = NoteCam(false, false); n.start(c, home); suspend fun wait(s: String, f: () -> Boolean) { val t0 = System.currentTimeMillis(); while (!f() && System.currentTimeMillis() - t0 < 90_000) delay(200); say("$s ${f()} after ${System.currentTimeMillis() - t0}") }
            wait("rolling") { n.rolling }; delay(3000); shot(n.rig, 480, 480, "f-back"); n.flip(); delay(1500); wait("front") { n.rig.lit }; delay(2500); shot(n.rig, 480, 480, "f-front"); n.both(); delay(1500); wait("both") { n.rig.lit && n.rig.dual }; delay(2500); shot(n.rig, 480, 480, "f-dual"); n.flip(); delay(1500); shot(n.rig, 480, 480, "f-swap"); n.pause(); delay(2000); n.pause(); delay(2000)
            val sent = CompletableDeferred<File>(); n.stop(true) { f, _, s -> say("sent $s s, ${f.length()} bytes"); f.copyTo(File(dir, "f.mp4"), true); sent.complete(f) }; say("stopped ${withTimeoutOrNull(60_000) { sent.await() } != null}"); CamLog.text(c).lines().forEach { say(it) } }.onFailure { say("note FAILED $it") }
        for (k in listOf('n', 's')) if (k in what) runCatching { val story = k == 's'; val w = if (story) 1080 else 480; val h = if (story) 1920 else 480; val rig = if (story) Rig(720, 1280, true, 4_500_000) else Rig(480, 480, false, 1_700_000); if (story) rig.inset = floatArrayOf(.74f, .2f, .2f); rig.onError = { say("rig error $it") }; val eyes = Eyes(rig, story); val o = androidx.lifecycle.ProcessLifecycleOwner.get()
            suspend fun lit(n: String) { val t0 = System.currentTimeMillis(); while (System.currentTimeMillis() - t0 < 120_000) { val p = rig.photo(w / 4, h / 4); if (p != null && (0 until p.width step 7).any { p.getPixel(it, p.height / 2) and 0xFFFFFF > 0x101010 }) break; delay(1500) }; say("$n lit after ${System.currentTimeMillis() - t0}, drawn ${rig.drawn}"); shot(rig, w, h, "$k-$n") }
            if (story) { say("dual " + eyes.bind(c, o, false, true)); lit("dual"); rig.swap = true; shot(rig, w, h, "$k-swap"); rig.swap = false }; say("one " + eyes.bind(c, o, false, false)); lit("one")
            val f = File(dir, "$k.mp4"); rig.record(f, true) { say("record $it") }; delay(25_000); say("before pause ${rig.seconds} coded ${rig.coded}"); rig.pause(true); delay(4000); say("paused at ${rig.seconds}"); rig.pause(false); delay(15_000); say("before stop ${rig.seconds} coded ${rig.coded}")
            val done = CompletableDeferred<Float?>(); rig.stop { done.complete(it) }; say("file ${done.await()} s, ${f.length()} bytes"); eyes.close(); rig.release() }.onFailure { say("rig FAILED $it"); android.util.Log.e("CHECK", "rig", it) }
        say("END") } }
}
