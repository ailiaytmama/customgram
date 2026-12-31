package app.customgram

import android.app.Application
import app.customgram.core.Webm
import app.customgram.ui.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.*

@RunWith(RobolectricTestRunner::class) @Config(sdk = [35], application = Application::class)
class FilesTest {
    private val dir = File("/tmp/themes").apply { mkdirs() }; private val ctx get() = RuntimeEnvironment.getApplication()
    private fun file(n: String, b: ByteArray) = File(dir, n).apply { writeBytes(b) }
    @Test fun androidTheme() { val jpg = File("/tmp/shots-a.png").readBytes(); val t = "// comment\nwindowBackgroundWhite=-15198184\nchat_outBubble=#FF336699\nchat_messageTextOut=-1\nchat_inBubble=#ff202020\nchat_messageTextIn=#FFEEEEEE\nchats_actionBackground=#FFFF8800\nbroken\n".toByteArray() + "WPS\n".toByteArray() + jpg + "\nWPE\n".toByteArray()
        val r = ThemeFile.attheme(t); assertArrayEquals(jpg, r.picture); assertEquals(0xFF336699, r.colors["chat_outBubble"]); assertEquals(0xFF181818, r.colors["windowBackgroundWhite"])
        val (c, w) = ThemeFile.read(ctx, file("Моя_тема.attheme", t), "Моя_тема.attheme"); assertEquals("Моя тема", c.name); assertEquals(Back.PHOTO, c.chat.kind); assertArrayEquals(jpg, File(c.chat.photo).readBytes()); assertEquals(0xFFFF8800, c.colors["accent"]); assertEquals(0xFF336699, c.colors["outA"]); assertTrue(w.isEmpty()) }
    @Test fun desktopTheme() { val p = "windowBg: #1e2c3a; // main\n/* note */ windowFg: #ffffff;\nmsgOutBg: windowBgActive;\nwindowBgActive: #2b5278ff;\nmsgInBg: #18253380;\nhistoryTextOutFg: windowFg;\nhistoryTextInFg: windowFg;"; val c = ThemeFile.palette(p); assertEquals(0xFF2B5278, c["msgOutBg"]); assertEquals(0x80182533, c["msgInBg"])
        val f = File(dir, "a.tdesktop-theme"); ZipOutputStream(f.outputStream()).use { z -> z.putNextEntry(ZipEntry("colors.tdesktop-theme")); z.write(p.toByteArray()); z.closeEntry(); z.putNextEntry(ZipEntry("background.png")); z.write(File("/tmp/shots-b.png").readBytes()); z.closeEntry() }; val (x, _) = ThemeFile.read(ctx, f, "a.tdesktop-theme"); assertEquals(Back.PHOTO, x.chat.kind); assertEquals(0xFF1E2C3A, x.colors["bg"]); assertEquals(0xFF2B5278, x.colors["outA"]) }
    @Test fun appleTheme() { val t = "name: Ночь\nbasedOn: night\ndark: true\nlist:\n  plainBg: 000000\n  primaryText: ffffff\n  accent: 3e88f7\nchat:\n  defaultWallpaper: 598bf6 7a5eef d67cff\n  message:\n    incoming:\n      bubble:\n        withWp:\n          bg: 262628\n      primaryText: ffffff\n    outgoing:\n      bubble:\n        withWp:\n          bg: 313131\n"
        val (c, _) = ThemeFile.read(ctx, file("n.tgios-theme", t.toByteArray()), "n.tgios-theme"); assertEquals("Ночь", c.name); assertEquals(0xFF262628, c.colors["inA"]); assertEquals(0xFF3E88F7, c.colors["accent"]); assertEquals(3, c.chat.colors.size) }
    @Test fun xTheme() { val t = "!\nname: \"Ink\"\n@\nbubbleCorner: 18\n#\nfilling, background: #101418\ntext: #fff\nbubbleOut_background: #2F6EA5\nbubbleIn_background: #1C2530\n"; val (c, _) = ThemeFile.read(ctx, file("i.tgx-theme", t.toByteArray()), "i.tgx-theme"); assertEquals("Ink", c.name); assertEquals(0xFF2F6EA5, c.colors["outA"]); assertEquals(0xFFFFFFFF, c.colors["text"]) }
    @Test fun ownThemeSurvivesTheTrip() { Words.load(ctx); Words.put("в сети", "в дурке"); val c = Cfg(theme = Theme.Ash, name = "Мой \"вид\"/1", formOut = Form.Stamp, colors = mapOf("accent" to 0xFFAA0011), fx = mapOf(Fx.Snow to .4f), chat = Back(Back.PHOTO, photo = "/tmp/shots-a.png", zoom = 1.7f, turn = 12f)); val f = ThemeFile.write(ctx, c, true); val (x, w) = ThemeFile.read(ctx, f, f.name); assertEquals("в дурке", w["в сети"]); assertArrayEquals(File("/tmp/shots-a.png").readBytes(), File(x.chat.photo).readBytes()); assertEquals(c.copy(chat = c.chat.copy(photo = "")), x.copy(chat = x.chat.copy(photo = ""))); Words.putAll(emptyMap()) }
    @Test fun brokenFilesAreRefused() { for ((n, b) in listOf("x.attheme" to "hello", "x.cgtheme" to "nope", "x.tdesktop-theme" to "PK??", "x.tgx-theme" to "")) assertTrue(n, runCatching { ThemeFile.read(ctx, file(n, b.toByteArray()), n) }.isFailure) }
    /** Settings of 0.2 were stored in another way; nothing may crash on them, and unknown fields of later versions are ignored. */
    @Test fun oldAndNewSettings() { val c = Style.json.decodeFromString<Cfg>("{\"theme\":\"Ash\",\"future\":1,\"formOut\":\"Nonsense\"}"); assertEquals(Theme.Ash, c.theme); assertEquals(Form.Auto, c.formOut) }
    @Test fun backgroundOfTheOldVersionIsKept() { ctx.getSharedPreferences("style", 0).edit().putString("cfg", "{\"theme\":\"Own\",\"bubble\":0,\"textSize\":16,\"motion\":true,\"scene\":0,\"fog\":0.35,\"dim\":0.6,\"photo\":\"/tmp/shots-a.png\",\"glass\":true,\"swipe\":2,\"noteFirst\":true}").commit(); Style.load(ctx); val c = Style.cfg.value; assertEquals(Back.PHOTO, c.chat.kind); assertEquals("/tmp/shots-a.png", c.chat.photo); assertEquals(.6f, c.chat.dim); assertEquals(2, c.swipe); assertNull(c.photo) }
    @Test fun transparentVideoStickers() { val c = Webm.parse(File("/tmp/w/e.webm").readBytes()); assertEquals(100, c.w); assertEquals(100, c.h); assertEquals(60, c.color.size); assertEquals(60, c.alpha.size); assertTrue(c.alpha.all { it.isNotEmpty() }); assertTrue(c.ms.last() in 1900..2000) }
}
