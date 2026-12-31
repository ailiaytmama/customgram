package app.customgram

import android.app.Application
import app.customgram.core.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.*
import org.drinkless.tdlib.TdApi
import java.io.File

/** Robolectric has no Android Keystore, so the vault is kept in memory here. */
@Implements(Vault::class) class MemVault { companion object { val m = HashMap<String, ByteArray>() }
    @Implementation fun put(n: String, v: ByteArray) { m[n] = v }; @Implementation fun get(n: String): ByteArray? = m[n]; @Implementation fun remove(n: String) { m.remove(n) }; @Implementation fun dbKey() = ByteArray(32) { 7 } }

/** Runs the real core against the real TDLib library. Skipped when the host library is not built. */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [35], application = Application::class, shadows = [MemVault::class], instrumentedPackages = ["app.customgram.core"])
class CoreTest {
    private fun await(what: String, f: () -> Boolean) { val t = System.currentTimeMillis(); while (!f()) { if (System.currentTimeMillis() - t > 20000) fail("timeout: $what, auth=${Tg.auth.value}"); Thread.sleep(30) } }
    private fun code(f: suspend () -> Unit): String = runBlocking { try { f(); "ok" } catch (e: TdError) { "${e.code} ${e.message}" } }

    @Test fun core() {
        val lib = System.getenv("TDJNI"); Assume.assumeTrue(lib != null && File(lib).exists())
        Tg.keys = 12345 to "0123456789abcdef0123456789abcdef"
        Tg.start(RuntimeEnvironment.getApplication())
        await("asks for phone") { Tg.auth.value == Auth.Phone }
        println("proxy link: " + code { Tg.addProxyLink("https://t.me/proxy?server=127.0.0.1&port=1443&secret=dd0123456789abcdef0123456789abcdef") })
        await("proxy listed") { Tg.proxies.value.any { it.enabled && it.port == 1443 && it.type == "MTProto" } }
        println("bad link: " + code { Tg.addProxyLink("https://example.com") }); println("socks: " + code { Tg.addProxy("127.0.0.1", 1080, false, "", "") })
        await("socks listed") { Tg.proxies.value.any { it.type == "SOCKS5" && it.enabled } }
        await("ping") { Tg.proxies.value.all { it.ping != null } }; println(Tg.proxies.value)
        Tg.useProxy(null); await("proxy off") { Tg.proxies.value.none { it.enabled } }
        // Not signed in: every request must cross the Java/C++ border intact and come back as a plain error, not a crash.
        val f = File.createTempFile("test", ".jpg").apply { writeBytes(ByteArray(10)) }
        Tg.sendText(1, "привет", 5); Tg.sendAll(1, listOf(Tg.photo(f, 10, 10, "подпись"), Tg.video(f, 10, 10, 2), Tg.doc(f)), 5); Tg.sendAll(1, List(12) { Tg.photo(f, 10, 10) }); Tg.sendVoice(1, f, 3, ByteArray(63)); Tg.sendNote(1, f, 480, 5); Tg.sendSticker(1, StickerUi(1, null, "tgs", null, "👍", 512, 512)); Tg.sendGif(1, GifUi(1, null, null, 10, 10, 2)); Tg.forward(1, listOf(3, 2), 2); Tg.pin(1, 2, true); Tg.archive(1, true); Tg.deleteAll(1, listOf(1, 2), true); Tg.editText(1, 2, "x", false); Tg.editText(1, 2, "x", true)
        Tg.react(1, 2, "👍", true); Tg.delete(1, 2, true); Tg.saveDraft(1, "черновик"); Tg.action(1, true); Tg.resend(1, 2); Tg.loadMore(); Tg.loadContacts(); Tg.togglePin(1, true); Tg.openChat(1); Tg.loadOlder(); Tg.loadNewer(); Tg.jump(5); Tg.toLatest(); Tg.openChat(1, 7); Tg.closeChat()
        runBlocking { println("more " + More.recent() + More.favorite() + More.sets() + More.gifs() + More.sessions() + More.blocked() + More.ideas() + More.storage() + More.topics(1) + More.shared(1, 0, 0) + More.privacyOf(0) + More.me()) }
        for (i in More.privacy.indices) println("privacy $i " + code { More.setPrivacy(i, 1) }); println("scope " + code { More.setScope(Kind.Group, true) } + ", folder " + code { More.saveFolder(More.FolderEdit(0, "Тест", contacts = true, chats = listOf(1))) } + ", clear " + code { More.clearFiles() } + ", group " + code { More.newGroup("x", listOf(1)) } + ", channel " + code { More.newChannel("x", "") } + ", photo " + code { More.setPhoto(f) } + ", me " + code { More.saveMe(MeUi(1, "", "", "", "", "", null), "a", "b", "c", "d") })
        println("rights " + runBlocking { Tg.rights(1, 2) } + " search " + runBlocking { Tg.search("тест") })
        println("getMe: " + code { Tg.ask(TdApi.GetMe()) })
        val song = Song(1, 1, null, 10, Track.Music, "a", "b", 3); Tg.sendText(1, "жирный 🙂", 0, listOf(Span(0, 6, "b"), Span(7, 9, "e", "5368324170671202286"), Span(0, 3, "a", "https://example.com"), Span(0, 2, "quote"))); Tg.react(1, 2, "c:5368324170671202286", true); Tg.emoji(5368324170671202286L); Tg.fetch(1, 0)
        println("new " + runBlocking { listOf(More.gifts(1, 1, ""), More.songs(1), More.common(1), More.emojiSets(), More.emojiIdeas(), More.statuses(), More.findEmoji("кот"), More.activeStories(1), More.pageStories(1, 0), More.pageStories(1, 0, true), More.viewers(1), More.storyBlock(), Tg.reactions(1, 2), Tg.part(1, 0, 10)) })
        More.openStory(1, 1); More.closeStory(1, 1); More.likeStory(1, 1, true); More.dropStory(1, 1); More.keepStory(1, 1, true); More.answerStory(1, 1, "да"); println("speech " + code { Tg.recognize(1, 2, 5) } + ", song " + code { More.keepSong(song, true) } + ", status " + code { More.setStatus(5L) } + ", no status " + code { More.setStatus(0L) } + ", set " + code { More.addSet(1) } + ", theme " + code { More.themeLink("https://t.me/addtheme/x") })
        for (w in More.Who.entries) println("story $w " + code { More.postStory(f, w == More.Who.Close, 3.0, 1.0, false, "подпись", 24, w, listOf(1), true, false) })
        Thread.sleep(500); println("CORE OK")
    }
    private fun <T : Any> fill(o: T): T { o.javaClass.fields.filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) }.forEach { f -> if (f.get(o) == null) when { f.type == String::class.java -> f.set(o, ""); f.type.isArray -> f.set(o, java.lang.reflect.Array.newInstance(f.type.componentType, 0)) } }; return o }
    private fun text(s: String) = TdApi.FormattedText(s, emptyArray())
    private fun file(i: Int) = TdApi.File(i, 100, 100, fill(TdApi.LocalFile()), fill(TdApi.RemoteFile()))

    /** Feeds made-up updates through the same entry point TDLib uses. */
    @Test fun mapping() {
        val up = Tg::class.java.getDeclaredMethod("onUpdate", TdApi.Object::class.java).apply { isAccessible = true }; fun send(o: TdApi.Object) { up.invoke(Tg, o) }
        val pub = listOf("publishRoom", "publishChats").map { Tg::class.java.getDeclaredMethod(it).apply { isAccessible = true } }
        fun user(id: Long, n: String) = fill(TdApi.User()).apply { this.id = id; firstName = n; type = TdApi.UserTypeRegular(); status = TdApi.UserStatusOffline(1700000000) }
        send(TdApi.UpdateUser(user(7, "Лёха")))
        fun chat(id: Long, t: TdApi.ChatType, title: String, order: Long) = fill(TdApi.Chat()).apply { this.id = id; type = t; this.title = title; permissions = TdApi.ChatPermissions().apply { canSendBasicMessages = true }; notificationSettings = fill(TdApi.ChatNotificationSettings()); positions = arrayOf(TdApi.ChatPosition(TdApi.ChatListMain(), order, false, null)); lastReadOutboxMessageId = 5 }
        send(TdApi.UpdateNewChat(chat(7, TdApi.ChatTypePrivate(7), "Лёха", 10))); send(TdApi.UpdateNewChat(chat(-100, TdApi.ChatTypeSupergroup(100, false), "Гараж", 20)))
        send(TdApi.UpdateChatEmojiStatus(7, TdApi.EmojiStatus(TdApi.EmojiStatusTypeCustomEmoji(77), 0))); send(TdApi.UpdateChatActiveStories(TdApi.ChatActiveStories(7, TdApi.StoryListMain(), 5, false, 1, arrayOf(TdApi.StoryInfo(1, 0, false, false), TdApi.StoryInfo(2, 0, false, false)))))
        send(TdApi.UpdateSupergroup(fill(TdApi.Supergroup()).apply { id = 100; memberCount = 5; status = TdApi.ChatMemberStatusMember() }))
        val room = Class.forName("app.customgram.core.Tg\$Room").declaredConstructors.first { it.parameterCount == 2 }.apply { isAccessible = true }.newInstance(-100L, 0).also { r -> r.javaClass.getDeclaredField("ready").apply { isAccessible = true }.set(r, true) }; Tg::class.java.getDeclaredField("room").apply { isAccessible = true }.set(Tg, room)
        val all: List<TdApi.MessageContent> = listOf(
            TdApi.MessageText(TdApi.FormattedText("привет https://t.me", arrayOf(TdApi.TextEntity(7, 12, TdApi.TextEntityTypeUrl()), TdApi.TextEntity(0, 900, TdApi.TextEntityTypeBold()))), null, null),
            fill(TdApi.MessagePhoto()).apply { photo = TdApi.Photo(false, null, arrayOf(TdApi.PhotoSize("x", file(1), 800, 600, IntArray(0)))); caption = text("подпись") }, fill(TdApi.MessageVoiceNote()).apply { voiceNote = TdApi.VoiceNote(5, ByteArray(63), "audio/ogg", null, file(2)); caption = text("") },
            fill(TdApi.MessageVideo()).apply { video = fill(TdApi.Video()).apply { video = file(3) }; caption = text("") }, fill(TdApi.MessageSticker()).apply { sticker = fill(TdApi.Sticker()).apply { sticker = file(4); format = TdApi.StickerFormatTgs() } },
            fill(TdApi.MessageDocument()).apply { document = fill(TdApi.Document()).apply { document = file(5) }; caption = text("") }, fill(TdApi.MessageAudio()).apply { audio = fill(TdApi.Audio()).apply { audio = file(6) }; caption = text("") }, fill(TdApi.MessageVideoNote()).apply { videoNote = fill(TdApi.VideoNote()).apply { video = file(8) } },
            fill(TdApi.MessageAnimation()).apply { animation = fill(TdApi.Animation()).apply { animation = file(9) }; caption = text("") }, TdApi.MessageAnimatedEmoji(null, "🔥"), TdApi.MessageChatAddMembers(longArrayOf(7, 8)), TdApi.MessagePinMessage(1), TdApi.MessageCall(1, true, null, 65), TdApi.MessageUnsupported(), fill(TdApi.MessageRichMessage()).apply { message = fill(TdApi.RichMessage()) }, TdApi.MessageExpiredPhoto(),
            fill(TdApi.MessageLocation()).apply { location = TdApi.Location(1.0, 2.0, 0.0) }, fill(TdApi.MessageContact()).apply { contact = fill(TdApi.Contact()) })
        all.forEachIndexed { i, c -> val m = fill(TdApi.Message()).apply { id = i + 1L; chatId = -100; senderId = TdApi.MessageSenderUser(7); isOutgoing = i % 2 == 0; date = 1700000000 + i; content = c; if (i == 3) replyTo = fill(TdApi.MessageReplyToMessage()).apply { chatId = -100; messageId = 1 }; if (i == 4) forwardInfo = TdApi.MessageForwardInfo(TdApi.MessageOriginHiddenUser("Аноним"), 1, null, "") }
            send(TdApi.UpdateNewMessage(m)); send(TdApi.UpdateChatLastMessage(-100, m, arrayOf(TdApi.ChatPosition(TdApi.ChatListMain(), 20, true, null)))); pub.forEach { it.invoke(Tg) } }
        val o = Tg.open.value!!; assertEquals(all.size, o.msgs.size); assertTrue(o.canWrite); assertEquals("5 участников", o.status); Tg.lists.value[0]!!.first { it.title == "Лёха" }.let { assertEquals(77L, it.badge); assertEquals(2, it.ring) }; assertEquals(1, Tg.rings.value.first { it.chat == 7L }.fresh); assertEquals(listOf("Гараж", "Лёха"), Tg.lists.value[0]!!.map { it.title }); assertTrue(Tg.lists.value[0]!![0].pinned)
        o.msgs.forEach { println("MSG ${it.id} ${it.out} ${it.sent} ${it.sender} [${it.text.take(40)}] ${it.body.javaClass.simpleName} re=${it.replyName}/${it.replyText} fwd=${it.forwarded}") }
        send(TdApi.UpdateMessageSendSucceeded(fill(TdApi.Message()).apply { id = 500; chatId = -100; senderId = TdApi.MessageSenderUser(7); content = all[0] }, 1)); send(TdApi.UpdateDeleteMessages(-100, longArrayOf(2, 3), true, false)); pub[0].invoke(Tg)
        assertEquals(500L, Tg.open.value!!.msgs.first().id); assertEquals(all.size - 2, Tg.open.value!!.msgs.size); Tg.closeChat()
    }
    @Test fun wave() { val src = List(200) { it }; val w = TextOf.wave(TextOf.packWave(src)); assertEquals(28, w.size); assertTrue(w.first() < .1f && w.last() > .95f && w.zipWithNext().all { (a, b) -> b >= a }) }
    /** Album parts share an id and must land in one row; the newest message stays first. */
    private fun item(i: Long, a: Long): MsgUi { val t = if (i == 7L) "подпись" else ""; return MsgUi(i, 1, true, t, "", 0, album = a, body = Body.Photo(Pic(1, null, null, 100, 100))) }
    @Test fun albums() { val c = app.customgram.ui.cells(listOf(item(9, 0), item(8, 5), item(7, 5), item(6, 5), item(5, 4), item(4, 0))); assertEquals(listOf(1, 3, 1, 1), c.map { it.msgs.size }); assertEquals("подпись", c[1].main.text); assertEquals(6L, c[1].key)
        for (n in 1..14) assertEquals(n, app.customgram.ui.split(List(n) { 1f }).sum()) }
    @Test fun words() { assertEquals("1 участник", TextOf.count(1, listOf("участник", "участника", "участников"))); assertEquals("12 участников", TextOf.count(12, listOf("участник", "участника", "участников"))) }
}
