package app.customgram

import android.app.Application
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.fillMaxWidth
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
    private fun seed(auth: Auth = Auth.Ready) {
        Style.set { Cfg(motion = false) }; Tg.auth.value = auth; Tg.conn.value = Conn.Ready; Tg.chats.value = chats; Tg.me.value = "Тест"; Nav.tab.value = Tab.Chats; Nav.chat.value = 0; Tg.open.value = null
        Tg.folders.value = listOf(FolderUi(0, "Все"), FolderUi(1, "Личные"), FolderUi(2, "Группы"), FolderUi(3, "Каналы"))
    }
    private fun room() { Tg.open.value = OpenUi(1, "Лёха", "в сети", Kind.Person, null, msgs()); Nav.chat.value = 1 }
    private fun shot(n: String) { rule.waitForIdle(); rule.onRoot().captureRoboImage("build/shots/$n.png") }

    @Test fun phone() { seed(); rule.setContent { Root() }
        for (t in Theme.entries) { Style.set { copy(theme = t) }; Nav.chat.value = 0; Nav.tab.value = Tab.Chats; shot("${t.name}-list"); room(); shot("${t.name}-chat"); Nav.chat.value = 0; Nav.tab.value = Tab.Style; shot("${t.name}-style") } }
    @Test @Config(qualifiers = "w852dp-h880dp-xhdpi") fun fold() { seed(); room(); rule.setContent { Root() }; for (t in Theme.entries) { Style.set { copy(theme = t) }; shot("fold-${t.name}") } }
    @Test fun auth() { seed(Auth.Phone); rule.setContent { Root() }; shot("auth-phone"); Style.set { copy(theme = Theme.Ash) }; Tg.auth.value = Auth.NeedKeys; shot("auth-keys") }
    @Test fun burn() { seed(); rule.setContent { androidx.compose.foundation.layout.Column { listOf(0f, .5f, 1f).forEach { b -> Cigarette(b, androidx.compose.ui.Modifier.fillMaxWidth()) { T("0:42", 17f, androidx.compose.ui.graphics.Color.Black) } }; androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.gem_red), null) } }; shot("burn") }
    @Test fun input() { seed(); room(); Style.set { copy(theme = Theme.Ash) }; rule.setContent { Root() }; rule.onNode(hasSetTextAction()).performTextInput("Длинное сообщение, которое занимает несколько строк подряд, чтобы проверить, как растёт поле ввода"); shot("input-ash"); Style.set { copy(theme = Theme.Pendant, stone = Stone.Blue, metal = Metal.Gold, bubble = 2) }; shot("input-pendant") }
}
