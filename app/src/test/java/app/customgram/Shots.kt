package app.customgram

import android.app.Application
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.*
import app.customgram.core.*
import app.customgram.ui.*
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w412dp-h892dp-xhdpi")
class Shots {
    @get:Rule val rule = createComposeRule()
    private val chats = listOf(
        ChatUi(1, "Лёха", "Ну ты где, мы уже на месте", "21:47", 3, pinned = true, online = true), ChatUi(2, "Кирилл", "печатает…", "21:30", 1, typing = true), ChatUi(3, "Мама", "Ты: Купи хлеба, если будешь мимо", "20:58", outRead = true),
        ChatUi(4, "Гараж", "Стас: завтра в семь", "19:12", 12, kind = Kind.Group, muted = true), ChatUi(5, "Марина Александровна Длиннофамильная", "Договорились", "18:40"), ChatUi(6, "Ночной город", "Новые фото: дождь на Садовой", "17:05", 1450, kind = Kind.Channel), ChatUi(7, "Избранное", "Список на неделю", "вчера", kind = Kind.Saved), ChatUi(8, "Тимур", "Скинь адрес", "вт"))
    private val now = (System.currentTimeMillis() / 1000).toInt()
    private fun msgs() = listOf(
        MsgUi(9, 1, false, "Ну ты где, мы уже на месте", "21:47", now), MsgUi(8, 1, true, "Понял. Возьму кофе", "21:43", now, Sent.Read, reactions = listOf(Triple("👍", 1, false))),
        MsgUi(7, 1, false, "", "21:42", now, body = Body.Voice(5, null, 42, List(28) { ((it * 37) % 23) / 23f }, false)),
        MsgUi(6, 1, true, "Да, минут через двадцать. Захватить что-нибудь по дороге? Тут как раз круглосуточный", "21:40", now, Sent.Sent, replyTo = 5, replyName = "Лёха", replyText = "Ну что, выбираешься сегодня?"),
        MsgUi(5, 1, false, "Ну что, выбираешься сегодня?", "21:38", now), MsgUi(4, 1, false, "Адрес: https://example.com/map и жирный текст", "21:37", now, spans = listOf(Span(7, 30, "a", "https://example.com/map"), Span(33, 39, "b"))), MsgUi(3, 1, true, "Ок", "20:01", now - 86400, Sent.Read))
    private fun seed(auth: Auth = Auth.Ready) { org.robolectric.shadows.ShadowLog.stream = System.out;
        loadArt(RuntimeEnvironment.getApplication()); coil3.SingletonImageLoader.setUnsafe { c -> coil3.ImageLoader.Builder(c).coroutineContext(kotlinx.coroutines.Dispatchers.Unconfined).components { add(coil3.decode.BitmapFactoryDecoder.Factory()) }.build() }; Style.set { Cfg(motion = false) }; Tg.auth.value = auth; Tg.conn.value = Conn.Ready; Tg.lists.value = mapOf(0 to chats, 1 to chats.take(3), -1 to chats.takeLast(2)); Tg.me.value = "Тест"; Nav.tab.value = Tab.Chats; Nav.stack.clear(); Tg.open.value = null
        Tg.folders.value = listOf(FolderUi(0, "Все"), FolderUi(1, "Личные"), FolderUi(2, "Группы"), FolderUi(3, "Каналы"))
    }
    private fun pic(n: String): Pic { val f = java.io.File("/tmp/shots-$n.png"); return Pic(n.hashCode(), f.path, null, android.graphics.BitmapFactory.decodeFile(f.path).width, android.graphics.BitmapFactory.decodeFile(f.path).height) }
    private fun room(m: List<MsgUi> = msgs()) { Tg.open.value = OpenUi(1, "Лёха", "в сети", Kind.Person, null, m, pinned = m.last()); Nav.stack.clear(); Nav.push(Page.Chat(1)) }
    private fun shot(n: String) { rule.waitForIdle(); repeat(4) { Thread.sleep(120); org.robolectric.shadows.ShadowLooper.idleMainLooper(); rule.waitForIdle() }; rule.onRoot().captureRoboImage("build/shots/$n.png") }

    @Test fun phone() { seed(); rule.setContent { Root() }
        for (t in Theme.entries) { Style.set { copy(theme = t) }; Nav.stack.clear(); Nav.tab.value = Tab.Chats; shot("${t.name}-list"); room(); shot("${t.name}-chat"); Nav.stack.clear(); Nav.tab.value = Tab.Prefs; shot("${t.name}-prefs"); Nav.push(Page.Prefs("style")); shot("${t.name}-style") } }
    @Test fun album() { seed(); rule.setContent { Root() }; val names = listOf("a", "b", "c", "d", "e"); val al = names.mapIndexed { i, n -> MsgUi(20L + i, 1, true, if (i == 0) "Пять фото одним сообщением" else "", "21:50", now, Sent.Read, album = 77, body = Body.Photo(pic(n))) }.reversed(); val one = MsgUi(19, 1, false, "", "21:49", now, body = Body.Photo(pic("b"))); for (t in listOf(Theme.Ash, Theme.Own)) { Style.set { copy(theme = t) }; room(al + one + msgs()); shot("album-${t.name}") }; Nav.stack.clear(); Nav.push(Page.Prefs("chats")); shot("prefs-chats") }
    @Test @Config(qualifiers = "w852dp-h880dp-xhdpi") fun fold() { seed(); room(); rule.setContent { Root() }; for (t in Theme.entries) { Style.set { copy(theme = t) }; shot("fold-${t.name}") } }
    @Test fun auth() { seed(Auth.Phone); rule.setContent { Root() }; shot("auth-phone"); Style.set { copy(theme = Theme.Ash) }; shot("auth-ash") }
    @Test fun burn() { seed(); val list = listOf(0f to 84f, 100f to 180f, 240f to 40f, 380f to 170f).map { (b, a) -> CigState().apply { burned = b; ash = a; if (b == 240f) { fall = .22f; flare = 1f }; if (b == 380f) level = .8f } }; rule.setContent { androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF1A1A1A))) { list.forEach { Cigarette(it, false, androidx.compose.ui.Modifier.fillMaxWidth().height(110.dp)) {} }; androidx.compose.foundation.layout.Box { Smoke({ 500f }, { 1f }, false, androidx.compose.ui.Modifier.fillMaxWidth().height(400.dp)) } } }; shot("burn") }
    @Test fun input() { seed(); room(); Style.set { copy(theme = Theme.Ash) }; rule.setContent { Root() }; rule.onNode(hasSetTextAction()).performTextInput("Длинное сообщение, которое занимает несколько строк подряд, чтобы проверить, как растёт поле ввода"); shot("input-ash"); Style.set { copy(theme = Theme.Pendant, stone = Stone.Blue, metal = Metal.Gold, bubble = 2) }; shot("input-pendant") }
}
